package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.runner.StockWarmUpRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排队层打开（traffic.queue.enabled=true）时的"预减库存"测试。
 */
@DisplayName("预减库存（排队层开关打开）")
class EnrollmentPreDeductTests extends AbstractEnrollmentTest {

    @Autowired
    private StockWarmUpRunner warmUpRunner;

    // ---------- 预热 ----------

    @Test
    @DisplayName("发布课程时，批次名额预热进 Redis")
    void publishWarmsUpRedis() {
        SelectBatch b = publishedBatch(5);

        assertThat(redisStock(b.getId())).isEqualTo("5");
        assertThat(redisSet(b.getId())).isEmpty();
    }

    @Test
    @DisplayName("启动预热以数据库为准：库存取 stock，已抢集合取已选上的学生")
    void startupWarmUpFollowsDatabase() {
        Course c = newCourse(1);   // 直接造一门已发布的课程，没走发布流程，所以 Redis 里还没有键
        SelectBatch b = newBatch(c.getId(), 5);
        List<User> users = newUsers(2);
        for (User u : users) {
            insertEnrollment(u.getId(), c.getId(), b.getId());
        }
        b.setStock(3);              // 5 个名额，已经有 2 人选上，剩 3
        batchMapper.updateById(b);
        assertThat(redisStock(b.getId())).isNull();

        warmUpRunner.run(null);

        assertThat(redisStock(b.getId())).isEqualTo("3");
        assertThat(redisSet(b.getId())).containsExactlyInAnyOrder(
                String.valueOf(users.get(0).getId()), String.valueOf(users.get(1).getId()));
    }

    // ---------- 选课：成功、重复、已满 ----------

    @Test
    @DisplayName("选课成功：数据库和 Redis 的名额都少 1，学生进了已抢集合")
    void enrollSuccess() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        assertThat(enrollmentService.enroll(u.getId(), GRADE, b.getId())).isNull();

        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(2);
        assertThat(redisStock(b.getId())).isEqualTo("2");
        assertThat(redisSet(b.getId())).containsExactly(String.valueOf(u.getId()));
    }

    @Test
    @DisplayName("重复选课：被拒绝，名额不再减少")
    void duplicateRejected() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);
        assertThat(enrollmentService.enroll(u.getId(), GRADE, b.getId())).isNull();

        String second = enrollmentService.enroll(u.getId(), GRADE, b.getId());

        assertThat(second).contains("已经选过");
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(2);
        assertThat(redisStock(b.getId())).isEqualTo("2");
    }

    @Test
    @DisplayName("名额已满：后来的学生被拒绝")
    void soldOutRejected() {
        SelectBatch b = publishedBatch(1);
        List<User> users = newUsers(2);
        assertThat(enrollmentService.enroll(users.get(0).getId(), GRADE, b.getId())).isNull();

        String second = enrollmentService.enroll(users.get(1).getId(), GRADE, b.getId());

        assertThat(second).isEqualTo("名额已满");
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isZero();
        assertThat(redisStock(b.getId())).isEqualTo("0");   // 不会变成负数
    }

    @Test
    @DisplayName("已满的判断由 Redis 做出：Redis 说满了，数据库里即使还有名额也不会被写")
    void soldOutDecidedByRedis() {
        SelectBatch b = publishedBatch(5);
        User u = newUsers(1).get(0);
        redis.opsForValue().set("batch:stock:" + b.getId(), "0");   // 人为让 Redis 认为已满，数据库里其实还有 5 个

        String result = enrollmentService.enroll(u.getId(), GRADE, b.getId());

        assertThat(result).isEqualTo("名额已满");
        assertThat(dbEnrollments(b.getId())).isZero();   // 数据库一点没动
        assertThat(dbStock(b.getId())).isEqualTo(5);
    }

    // ---------- 预减之后数据库没通过：名额要还回去 ----------

    @Test
    @DisplayName("预减成功但数据库拒绝（已选过）：名额还回 Redis，学生移出已抢集合")
    void releaseWhenDatabaseRejects() {
        Course c = newCourse(0);
        SelectBatch b = newBatch(c.getId(), 3);
        User u = newUsers(1).get(0);
        assertThat(courseService.publishCourse(c.getId())).isNull();
        // 绕过选课流程，数据库里已经有这个学生的选课记录，但 Redis 的已抢集合里没有他
        insertEnrollment(u.getId(), c.getId(), b.getId());

        String result = enrollmentService.enroll(u.getId(), GRADE, b.getId());

        assertThat(result).contains("已经选过");
        assertThat(redisStock(b.getId())).isEqualTo("3");   // 先扣了 1，数据库拒绝后又还回来了
        assertThat(redisSet(b.getId())).isEmpty();
    }

    // ---------- 管理端的修改要同步到 Redis ----------

    @Test
    @DisplayName("发布、取消发布、新增、修改、删除批次，Redis 的名额键都跟着变")
    void adminChangesKeepRedisInSync() {
        Course c = newCourse(0);
        SelectBatch b1 = newBatch(c.getId(), 5);

        // 发布：有键
        assertThat(courseService.publishCourse(c.getId())).isNull();
        assertThat(redisStock(b1.getId())).isEqualTo("5");

        // 取消发布：键没了；再发布：键回来
        assertThat(courseService.unpublishCourse(c.getId())).isNull();
        assertThat(redisStock(b1.getId())).isNull();
        assertThat(redisSet(b1.getId())).isEmpty();
        assertThat(courseService.publishCourse(c.getId())).isNull();
        assertThat(redisStock(b1.getId())).isEqualTo("5");

        // 给已发布的课程新增一个批次（另一个年级）：新批次也有键
        SelectBatch b2 = form(c.getId(), 2025, 4);
        assertThat(batchService.addBatch(b2)).isNull();
        assertThat(redisStock(b2.getId())).isEqualTo("4");

        // 把总名额从 4 改成 7：库存按差值加 3
        SelectBatch edit = form(c.getId(), 2025, 7);
        edit.setId(b2.getId());
        assertThat(batchService.updateBatch(edit)).isNull();
        assertThat(redisStock(b2.getId())).isEqualTo("7");

        // 删除新增的批次：它的键没了，另一个批次不受影响
        assertThat(batchService.deleteBatch(b2.getId())).isNull();
        assertThat(redisStock(b2.getId())).isNull();
        assertThat(redisStock(b1.getId())).isEqualTo("5");
    }

    // ---------- 并发 ----------

    @Test
    @DisplayName("并发：200 个学生同时抢 50 个名额，恰好 50 人成功，不超卖")
    void manyStudentsCompeteForFewSeats() throws Exception {
        int capacity = 50;
        int students = 200;
        SelectBatch b = publishedBatch(capacity);
        List<Long> userIds = newUsers(students).stream().map(User::getId).toList();

        long start = System.nanoTime();
        List<String> results = enrollConcurrently(userIds, b.getId());
        long millis = (System.nanoTime() - start) / 1_000_000;

        long success = results.stream().filter(Objects::isNull).count();
        System.out.printf("【预减库存·开】%d 人抢 %d 个名额：成功 %d，失败 %d，用时 %d 毫秒%n",
                students, capacity, success, students - success, millis);

        assertThat(success).isEqualTo(capacity);
        assertThat(results.stream().filter(Objects::nonNull).toList()).allMatch("名额已满"::equals);
        assertThat(dbEnrollments(b.getId())).isEqualTo(capacity);
        assertThat(dbStock(b.getId())).isZero();
        assertThat(redisStock(b.getId())).isEqualTo("0");
        assertThat(redisSet(b.getId())).hasSize(capacity);
    }

    @Test
    @DisplayName("并发：同一个学生同时狂点 20 次，只选上一次")
    void sameStudentClickingManyTimes() throws Exception {
        SelectBatch b = publishedBatch(10);
        User u = newUsers(1).get(0);

        List<String> results = enrollConcurrently(Collections.nCopies(20, u.getId()), b.getId());

        assertThat(results.stream().filter(Objects::isNull).count()).isEqualTo(1);
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(9);
        assertThat(redisStock(b.getId())).isEqualTo("9");
        assertThat(redisSet(b.getId())).hasSize(1);
    }

    @Test
    @DisplayName("并发：有人预减成功但数据库拒绝，名额不会泄漏，Redis 和数据库最终一致")
    void failedAttemptsDoNotLeakSeats() throws Exception {
        // 80 个名额；其中 30 个学生"已经在数据库里选上了"（绕过 Redis 插入），库存是 50
        Course c = newCourse(0);
        SelectBatch b = newBatch(c.getId(), 80);
        List<User> already = newUsers(30);
        for (User u : already) {
            insertEnrollment(u.getId(), c.getId(), b.getId());
        }
        b.setStock(50);
        batchMapper.updateById(b);
        assertThat(courseService.publishCourse(c.getId())).isNull();   // 发布时 Redis 库存预热成 50，已抢集合是空的

        // 这 30 人再来点一次，加上 170 个新学生，一起抢
        List<Long> userIds = new java.util.ArrayList<>(already.stream().map(User::getId).toList());
        userIds.addAll(newUsers(170).stream().map(User::getId).toList());
        enrollConcurrently(userIds, b.getId());

        // 那 30 人会先抢到 Redis 名额，再被数据库拒绝并归还；归还前这些名额被暂时占着，
        // 所以新学生成功的人数可能少于 50（这是预减再回滚的固有特点），这里只检查不变量：
        long enrolled = dbEnrollments(b.getId());
        assertThat(enrolled).isBetween(30L, 80L);                              // 不超卖
        assertThat(dbStock(b.getId())).isEqualTo((int) (80 - enrolled));       // 数据库自己对得上
        assertThat(redisStock(b.getId())).isEqualTo(String.valueOf(dbStock(b.getId())));   // Redis 和数据库一致
        assertThat(redisSet(b.getId())).hasSize((int) (enrolled - 30));        // 已抢集合只含新选上的学生
    }

    /** 模拟管理端表单提交的批次：1 小时前开始、2 小时后结束 */
    private SelectBatch form(Long courseId, int grade, int capacity) {
        SelectBatch b = new SelectBatch();
        b.setCourseId(courseId);
        b.setGrade(grade);
        b.setRoundName("第一轮");
        b.setStartTime(LocalDateTime.now().minusHours(1));
        b.setEndTime(LocalDateTime.now().plusHours(2));
        b.setCapacity(capacity);
        return b;
    }
}
