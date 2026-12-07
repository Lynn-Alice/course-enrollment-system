package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.vo.EnrollResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排队模式（traffic.queue.async=true）下的并发端到端测试：消费者自己按定时间隔跑，测试等它把队列处理完。
 * 每 20 毫秒最多取 20 个，理论上落库速度上限约每秒 1000 个。
 */
@DisplayName("排队层（异步落库，并发端到端）")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "traffic.queue.async=true",
        "traffic.queue.consume-interval-ms=20",
        "traffic.queue.consume-batch-size=20"
})
class EnrollmentQueueConcurrencyTests extends AbstractEnrollmentTest {

    @Autowired
    private EnrollQueueService queueService;

    @Test
    @DisplayName("并发：200 个学生同时抢 50 个名额，恰好 50 人排上队并落库，不超卖，先来的先落库")
    void manyStudentsCompeteForFewSeats() throws Exception {
        int capacity = 50;
        int students = 200;
        SelectBatch b = publishedBatch(capacity);
        List<Long> userIds = newUsers(students).stream().map(User::getId).toList();

        long start = System.nanoTime();
        List<EnrollResult> results = submitConcurrently(userIds, b.getId());
        long acceptedMillis = (System.nanoTime() - start) / 1_000_000;

        // 受理阶段：恰好 50 个排上了队，其余 150 个当场被拒绝
        List<Long> queuedUsers = new ArrayList<>();
        for (int i = 0; i < students; i++) {
            if (results.get(i).getStatus() == EnrollResult.Status.QUEUED) {
                queuedUsers.add(userIds.get(i));
            } else {
                assertThat(results.get(i).getStatus()).isEqualTo(EnrollResult.Status.FAILED);
                assertThat(results.get(i).getMessage()).isEqualTo("名额已满");
            }
        }
        assertThat(queuedUsers).hasSize(capacity);

        // 等消费者把这 50 个都处理完
        waitUntil(() -> queuedUsers.stream().allMatch(
                id -> "SUCCESS".equals(queueService.getStatus(id, b.getId()))), 30);
        long totalMillis = (System.nanoTime() - start) / 1_000_000;
        System.out.printf("【排队层】%d 人抢 %d 个名额：受理全部请求用时 %d 毫秒，全部落库用时 %d 毫秒%n",
                students, capacity, acceptedMillis, totalMillis);

        assertThat(dbEnrollments(b.getId())).isEqualTo(capacity);
        assertThat(dbStock(b.getId())).isZero();
        assertThat(redisStock(b.getId())).isEqualTo("0");
        assertThat(redisSet(b.getId())).hasSize(capacity);
        assertThat(queueService.size()).isZero();

        // 公平性：落库的先后顺序，和抢到名额的先后顺序（request_time）一致
        List<LocalDateTime> requestTimes = enrollmentsOf(b.getId()).stream()
                .map(Enrollment::getRequestTime).toList();
        assertThat(requestTimes).isSorted();
    }

    @Test
    @DisplayName("并发：排队后落库失败的请求，名额不会泄漏，Redis 和数据库最终一致")
    void failedTasksDoNotLeakSeats() throws Exception {
        // 80 个名额；其中 30 个学生"已经在数据库里选上了"（绕过 Redis 插入），所以库存是 50
        Course c = newCourse(0);
        SelectBatch b = newBatch(c.getId(), 80);
        List<User> already = newUsers(30);
        for (User u : already) {
            insertEnrollment(u.getId(), c.getId(), b.getId());
        }
        b.setStock(50);
        batchMapper.updateById(b);
        assertThat(courseService.publishCourse(c.getId())).isNull();   // Redis 库存预热成 50，已抢集合是空的

        // 这 30 人再点一次，加上 170 个新学生，一起抢
        List<Long> userIds = new ArrayList<>(already.stream().map(User::getId).toList());
        userIds.addAll(newUsers(170).stream().map(User::getId).toList());
        List<EnrollResult> results = submitConcurrently(userIds, b.getId());

        // 等所有"排上队"的请求都处理完（状态不再是 QUEUED）
        List<Long> queuedUsers = new ArrayList<>();
        for (int i = 0; i < userIds.size(); i++) {
            if (results.get(i).getStatus() == EnrollResult.Status.QUEUED) {
                queuedUsers.add(userIds.get(i));
            }
        }
        waitUntil(() -> queuedUsers.stream().allMatch(id -> {
            String status = queueService.getStatus(id, b.getId());
            return status != null && !EnrollQueueService.STATUS_QUEUED.equals(status);
        }), 30);

        // 那 30 人先抢到名额，落库时被拒绝并归还；归还之前这些名额被暂时占着，
        // 所以新学生成功的人数可能少于 50（预减再回滚的固有特点），这里只检查不变量：
        long enrolled = dbEnrollments(b.getId());
        assertThat(enrolled).isBetween(30L, 80L);                              // 不超卖
        assertThat(dbStock(b.getId())).isEqualTo((int) (80 - enrolled));       // 数据库自己对得上
        assertThat(redisStock(b.getId())).isEqualTo(String.valueOf(dbStock(b.getId())));   // Redis 和数据库一致
        assertThat(redisSet(b.getId())).hasSize((int) (enrolled - 30));        // 已抢集合只含新选上的学生
        assertThat(queueService.size()).isZero();
    }
}
