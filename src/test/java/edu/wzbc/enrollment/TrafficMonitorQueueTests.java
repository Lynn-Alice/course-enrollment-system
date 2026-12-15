package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.runner.EnrollQueueConsumer;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 流量监控在排队模式（async）下的统计点：已受理（排队中）、消费者落库的成功和失败。
 * 和其他排队测试一样，消费者的定时间隔设成 10 分钟，由测试手动调用 consumer.consume() 推进。
 */
@DisplayName("流量监控：排队模式（已受理、排队落库成功和失败）")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "traffic.monitor.enabled=true",
        "traffic.queue.async=true",
        "traffic.queue.consume-interval-ms=600000",
        "traffic.queue.consume-batch-size=5"
})
class TrafficMonitorQueueTests extends AbstractEnrollmentTest {

    @Autowired
    private TrafficMonitorService monitor;

    @Autowired
    private EnrollQueueConsumer consumer;

    @Test
    @DisplayName("受理时记「已受理」，落库后记「排队落库成功」；落库结果不进每秒统计，同一个请求不会被算两次")
    void queuedThenPersisted() {
        SelectBatch b = publishedBatch(2);
        List<User> users = newUsers(3);

        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 已受理
        submitService.submit(users.get(1).getId(), GRADE, b.getId());   // 已受理
        submitService.submit(users.get(2).getId(), GRADE, b.getId());   // 名额已满
        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 还在排队时重复点，仍然是「已受理」

        TrafficStatsVO queued = monitor.snapshot();
        assertThat(total(queued, TrafficResult.QUEUED)).isEqualTo(3);
        assertThat(total(queued, TrafficResult.SOLD_OUT)).isEqualTo(1);
        assertThat(total(queued, TrafficResult.SUCCESS)).isZero();
        assertThat(total(queued, TrafficResult.PERSISTED_OK)).isZero();
        assertThat(queued.getQueueLength()).isEqualTo(2);

        consumer.consume();

        TrafficStatsVO done = monitor.snapshot();
        assertThat(total(done, TrafficResult.PERSISTED_OK)).isEqualTo(2);
        assertThat(total(done, TrafficResult.PERSISTED_FAILED)).isZero();
        assertThat(done.getQueueLength()).isZero();
        // 每秒统计只有 4 个请求（3 个已受理加 1 个已满），落库的 2 个不重复计入
        assertThat(done.getSeconds().stream().mapToLong(TrafficStatsVO.Second::total).sum()).isEqualTo(4);
    }

    @Test
    @DisplayName("排队期间课程被取消发布：消费者落库失败，记「排队落库失败」")
    void persistFailureIsRecorded() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);
        submitService.submit(u.getId(), GRADE, b.getId());
        assertThat(courseService.unpublishCourse(b.getCourseId())).isNull();   // 还没有人真正落库，允许取消发布

        consumer.consume();

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, TrafficResult.QUEUED)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.PERSISTED_FAILED)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.PERSISTED_OK)).isZero();
    }

    private long total(TrafficStatsVO snap, TrafficResult type) {
        return snap.getTotals().stream()
                .filter(t -> t.type().equals(type.name()))
                .findFirst().orElseThrow().count();
    }
}
