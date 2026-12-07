package edu.wzbc.enrollment;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.EnrollmentMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.mapper.UserMapper;
import edu.wzbc.enrollment.service.CourseService;
import edu.wzbc.enrollment.service.EnrollmentService;
import edu.wzbc.enrollment.service.EnrollmentSubmitService;
import edu.wzbc.enrollment.service.SelectBatchService;
import edu.wzbc.enrollment.vo.EnrollResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 选课测试的公共基类：连测试库 ces_test 和 Redis 1 号库，每个测试前后都清空，并提供造数据、查状态、模拟并发的小工具。
 * 注意：这里的测试直接调用 Service，不经过页面、Spring Security 和限流过滤器。
 */
@SpringBootTest
@ActiveProfiles("test")
abstract class AbstractEnrollmentTest {

    /** 测试学生的年级 */
    protected static final int GRADE = 2024;

    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected UserMapper userMapper;
    @Autowired protected CourseMapper courseMapper;
    @Autowired protected SelectBatchMapper batchMapper;
    @Autowired protected EnrollmentMapper enrollmentMapper;
    @Autowired protected CourseService courseService;
    @Autowired protected SelectBatchService batchService;
    @Autowired protected EnrollmentService enrollmentService;
    @Autowired protected EnrollmentSubmitService submitService;
    @Autowired protected StringRedisTemplate redis;

    private int userSeq = 0;

    @BeforeEach
    void cleanBeforeTest() {
        assertUsingTestDatabase();
        cleanDatabase();
        flushRedis();
    }

    @AfterEach
    void cleanAfterTest() {
        assertUsingTestDatabase();
        cleanDatabase();
        flushRedis();
    }

    // ---------- 安全检查和清理 ----------

    /** 清空数据之前先确认连的是 ces_test，绝不能在真实的 ces 库上执行删除 */
    private void assertUsingTestDatabase() {
        String db = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (!"ces_test".equals(db)) {
            throw new IllegalStateException("测试必须连 ces_test 库，现在连的是：" + db);
        }
    }

    /** 按外键的依赖顺序，先删子表再删父表 */
    private void cleanDatabase() {
        jdbc.execute("DELETE FROM enrollment");
        jdbc.execute("DELETE FROM select_batch");
        jdbc.execute("DELETE FROM course");
        jdbc.execute("DELETE FROM sys_user");
    }

    /** 清空 Redis 的 1 号库（先确认连的是 1 号库，不会动 0 号库）。Redis 不可用的测试类会覆盖成什么也不做 */
    protected void flushRedis() {
        if (redis.getConnectionFactory() instanceof LettuceConnectionFactory lettuce
                && lettuce.getDatabase() != 1) {
            throw new IllegalStateException("测试必须连 Redis 的 1 号库，现在连的是：" + lettuce.getDatabase());
        }
        redis.execute((RedisCallback<Object>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
    }

    // ---------- 造数据 ----------

    /** 造 n 个测试学生 */
    protected List<User> newUsers(int n) {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            User u = new User();
            u.setStudentNo("T" + (++userSeq));
            u.setName("测试学生" + userSeq);
            u.setPassword("x");
            u.setRole(0);
            u.setGrade(GRADE);
            userMapper.insert(u);
            users.add(u);
        }
        return users;
    }

    /** 直接往数据库里造一门课程（status：0 草稿，1 已发布） */
    protected Course newCourse(int status) {
        Course c = new Course();
        c.setName("测试课程");
        c.setTeacher("测试老师");
        c.setCredit(new BigDecimal("2.0"));
        c.setStatus(status);
        courseMapper.insert(c);
        return c;
    }

    /** 直接往数据库里造一个"正在进行中"的批次：1 小时前开始，2 小时后结束，剩余名额等于总名额 */
    protected SelectBatch newBatch(Long courseId, int capacity) {
        SelectBatch b = new SelectBatch();
        b.setCourseId(courseId);
        b.setGrade(GRADE);
        b.setRoundName("第一轮");
        b.setStartTime(LocalDateTime.now().minusHours(1));
        b.setEndTime(LocalDateTime.now().plusHours(2));
        b.setCapacity(capacity);
        b.setStock(capacity);
        batchMapper.insert(b);
        return b;
    }

    /** 最常用的场景：一门已发布的课程，加一个进行中的批次。走真正的发布流程，所以排队层打开时 Redis 也会预热 */
    protected SelectBatch publishedBatch(int capacity) {
        Course c = newCourse(0);
        SelectBatch b = newBatch(c.getId(), capacity);
        assertThat(courseService.publishCourse(c.getId())).isNull();
        return b;
    }

    /** 绕过选课流程，直接往 enrollment 表插一条记录（不改 stock，也不碰 Redis） */
    protected void insertEnrollment(Long userId, Long courseId, Long batchId) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setCourseId(courseId);
        e.setBatchId(batchId);
        e.setRequestTime(LocalDateTime.now());
        e.setFinishTime(LocalDateTime.now());
        enrollmentMapper.insert(e);
    }

    // ---------- 查状态 ----------

    protected String redisStock(Long batchId) {
        return redis.opsForValue().get("batch:stock:" + batchId);
    }

    protected Set<String> redisSet(Long batchId) {
        return redis.opsForSet().members("enroll:set:" + batchId);
    }

    protected int dbStock(Long batchId) {
        return batchMapper.selectById(batchId).getStock();
    }

    protected long dbEnrollments(Long batchId) {
        return enrollmentMapper.selectCount(
                new LambdaQueryWrapper<Enrollment>().eq(Enrollment::getBatchId, batchId));
    }

    /** 这个批次的所有选课记录，按写入数据库的先后（id 从小到大）排列 */
    protected List<Enrollment> enrollmentsOf(Long batchId) {
        return enrollmentMapper.selectList(new LambdaQueryWrapper<Enrollment>()
                .eq(Enrollment::getBatchId, batchId)
                .orderByAsc(Enrollment::getId));
    }

    // ---------- 模拟并发 ----------

    /**
     * 让这些学生"同时"调用 enroll（同步选课）：每个学生一个线程，先在起跑线等齐，再一起冲。
     * userIds 里可以有重复的 id（模拟同一个学生狂点）。
     * 返回每个请求的结果：null 表示选上了，否则是失败原因。
     */
    protected List<String> enrollConcurrently(List<Long> userIds, Long batchId) throws Exception {
        return runConcurrently(userIds, userId -> enrollmentService.enroll(userId, GRADE, batchId));
    }

    /** 让这些学生"同时"调用 submit（选课入口，排队模式下返回 QUEUED），返回每个请求的结果 */
    protected List<EnrollResult> submitConcurrently(List<Long> userIds, Long batchId) throws Exception {
        return runConcurrently(userIds, userId -> submitService.submit(userId, GRADE, batchId));
    }

    /** 一直等到条件成立，最多等 timeoutSeconds 秒；超时就让测试失败 */
    protected void waitUntil(BooleanSupplier condition, int timeoutSeconds) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("等了 " + timeoutSeconds + " 秒，条件还是没有成立");
            }
            Thread.sleep(20);
        }
    }

    private <T> List<T> runConcurrently(List<Long> userIds, Function<Long, T> action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(userIds.size());
        CountDownLatch ready = new CountDownLatch(userIds.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (Long userId : userIds) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return action.apply(userId);
            }));
        }
        ready.await();
        go.countDown();

        List<T> results = new ArrayList<>();
        for (Future<T> f : futures) {
            results.add(f.get(60, TimeUnit.SECONDS));   // 方法里抛了异常，这里会跟着抛出来，测试就失败
        }
        pool.shutdown();
        return results;
    }
}
