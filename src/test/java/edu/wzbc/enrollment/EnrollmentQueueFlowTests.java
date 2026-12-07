package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.runner.EnrollQueueConsumer;
import edu.wzbc.enrollment.runner.StockWarmUpRunner;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.vo.EnrollResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排队模式（traffic.queue.async=true）的流程测试。
 * 这里把消费者的定时间隔设成 10 分钟，也就是测试期间它不会自己跑，
 * 每个阶段都由测试手动调用 consumer.consume() 来推进，这样每一步之后的状态都能精确检查。
 * 类上的 @DirtiesContext 让测试结束后关掉这个 Spring 环境，免得它里面的消费者继续抢后面测试的队列。
 */
@DisplayName("排队层（异步落库，手动驱动消费者）")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "traffic.queue.async=true",
        "traffic.queue.consume-interval-ms=600000",
        "traffic.queue.consume-batch-size=5"
})
class EnrollmentQueueFlowTests extends AbstractEnrollmentTest {

    @Autowired
    private EnrollQueueService queueService;

    @Autowired
    private EnrollQueueConsumer consumer;

    @Autowired
    private StockWarmUpRunner warmUpRunner;

    @Test
    @DisplayName("受理时只入队不写库，消费者处理之后才落库")
    void acceptedWithoutTouchingDatabase() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        EnrollResult r = submitService.submit(u.getId(), GRADE, b.getId());

        assertThat(r.getStatus()).isEqualTo(EnrollResult.Status.QUEUED);
        // 受理之后：数据库一点没动，名额已经在 Redis 里扣了，任务在队列里，状态是 QUEUED
        assertThat(dbEnrollments(b.getId())).isZero();
        assertThat(dbStock(b.getId())).isEqualTo(3);
        assertThat(redisStock(b.getId())).isEqualTo("2");
        assertThat(redisSet(b.getId())).containsExactly(String.valueOf(u.getId()));
        assertThat(queueService.size()).isEqualTo(1);
        assertThat(queueService.getStatus(u.getId(), b.getId())).isEqualTo("QUEUED");

        consumer.consume();

        // 消费者处理之后：落库了，队列空了，状态变成 SUCCESS，Redis 库存不再变
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(2);
        assertThat(redisStock(b.getId())).isEqualTo("2");
        assertThat(queueService.size()).isZero();
        assertThat(queueService.getStatus(u.getId(), b.getId())).isEqualTo("SUCCESS");
        Enrollment e = enrollmentsOf(b.getId()).get(0);
        assertThat(e.getRequestTime()).isBeforeOrEqualTo(e.getFinishTime());   // 抢到名额在前，落库在后
    }

    @Test
    @DisplayName("排队期间重复点：仍然显示排队中，不会重复入队；选上之后再点才提示已选过")
    void duplicateWhileQueuedStaysQueued() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);
        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);
        assertThat(queueService.size()).isEqualTo(1);
        assertThat(redisStock(b.getId())).isEqualTo("2");   // 只扣了一次

        consumer.consume();
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);

        EnrollResult third = submitService.submit(u.getId(), GRADE, b.getId());
        assertThat(third.getStatus()).isEqualTo(EnrollResult.Status.FAILED);
        assertThat(third.getMessage()).contains("已经选过");
    }

    @Test
    @DisplayName("名额已满：后来的请求当场被拒绝，不进队列")
    void soldOutRejectedImmediately() {
        SelectBatch b = publishedBatch(1);
        List<User> users = newUsers(2);
        assertThat(submitService.submit(users.get(0).getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);

        EnrollResult second = submitService.submit(users.get(1).getId(), GRADE, b.getId());

        assertThat(second.getStatus()).isEqualTo(EnrollResult.Status.FAILED);
        assertThat(second.getMessage()).isEqualTo("名额已满");
        assertThat(queueService.size()).isEqualTo(1);
        assertThat(queueService.getStatus(users.get(1).getId(), b.getId())).isNull();
    }

    @Test
    @DisplayName("消费者按批次大小分批处理（削峰），并且先进先出")
    void consumerRespectsBatchSizeAndOrder() {
        SelectBatch b = publishedBatch(20);
        List<User> users = newUsers(12);
        for (User u : users) {
            assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                    .isEqualTo(EnrollResult.Status.QUEUED);
        }
        assertThat(queueService.size()).isEqualTo(12);

        // 批次大小是 5：每次只处理 5 个
        consumer.consume();
        assertThat(dbEnrollments(b.getId())).isEqualTo(5);
        assertThat(queueService.size()).isEqualTo(7);
        consumer.consume();
        assertThat(dbEnrollments(b.getId())).isEqualTo(10);
        assertThat(queueService.size()).isEqualTo(2);
        consumer.consume();
        assertThat(dbEnrollments(b.getId())).isEqualTo(12);
        assertThat(queueService.size()).isZero();

        // 先进先出：落库的先后顺序和提交的先后顺序一致，request_time 也是从小到大
        List<Long> submitted = users.stream().map(User::getId).toList();
        List<Enrollment> saved = enrollmentsOf(b.getId());
        assertThat(saved.stream().map(Enrollment::getUserId).toList()).isEqualTo(submitted);
        List<java.time.LocalDateTime> requestTimes = new ArrayList<>(saved.stream().map(Enrollment::getRequestTime).toList());
        assertThat(requestTimes).isSorted();
        for (User u : users) {
            assertThat(queueService.getStatus(u.getId(), b.getId())).isEqualTo("SUCCESS");
        }
    }

    @Test
    @DisplayName("消费时数据库拒绝（已选过）：状态记为失败，名额还回 Redis")
    void failedTaskReleasesSeat() {
        Course c = newCourse(0);
        SelectBatch b = newBatch(c.getId(), 3);
        User u = newUsers(1).get(0);
        assertThat(courseService.publishCourse(c.getId())).isNull();
        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);
        // 排队期间，数据库里被人绕过流程插了这个学生的选课记录
        insertEnrollment(u.getId(), c.getId(), b.getId());

        consumer.consume();

        String status = queueService.getStatus(u.getId(), b.getId());
        assertThat(status).startsWith("FAILED:").contains("已经选过");
        assertThat(redisStock(b.getId())).isEqualTo("3");   // 预扣的名额还回来了
        assertThat(redisSet(b.getId())).isEmpty();
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);   // 只有手动插的那一条
        assertThat(dbStock(b.getId())).isEqualTo(3);
    }

    @Test
    @DisplayName("排队期间课程被取消发布：落库前再检查，选课失败，数据库不写")
    void courseUnpublishedWhileQueued() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);
        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);
        assertThat(courseService.unpublishCourse(b.getCourseId())).isNull();   // 还没有人真正落库，允许取消发布

        consumer.consume();

        assertThat(queueService.getStatus(u.getId(), b.getId())).startsWith("FAILED:").contains("取消发布");
        assertThat(dbEnrollments(b.getId())).isZero();
        assertThat(dbStock(b.getId())).isEqualTo(3);
    }

    @Test
    @DisplayName("Redis 里没有这个批次的键（没预热）：排不了队，自动改走同步流程")
    void notWarmedFallsBackToSynchronous() {
        Course c = newCourse(1);   // 直接造已发布的课程，没走发布流程，Redis 里没有键
        SelectBatch b = newBatch(c.getId(), 3);
        User u = newUsers(1).get(0);

        EnrollResult r = submitService.submit(u.getId(), GRADE, b.getId());

        assertThat(r.getStatus()).isEqualTo(EnrollResult.Status.DONE);   // 同步选上了
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(2);
        assertThat(queueService.size()).isZero();
    }

    @Test
    @DisplayName("重启时：队列里没处理完的请求被丢弃，名额按数据库重新预热")
    void startupDiscardsLeftoverQueue() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);
        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);
        assertThat(redisStock(b.getId())).isEqualTo("2");

        warmUpRunner.run(null);   // 模拟重启时执行的启动预热

        assertThat(queueService.size()).isZero();
        assertThat(queueService.getStatus(u.getId(), b.getId())).isNull();
        assertThat(redisStock(b.getId())).isEqualTo("3");   // 数据库里还没有人选上，名额回到 3
        assertThat(redisSet(b.getId())).isEmpty();
    }
}
