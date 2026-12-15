package edu.wzbc.enrollment;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.EnrollResult;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 监控总开关关闭（默认）：什么都不统计，只有限流次数照旧累计；文件日志子开关关闭时不输出日志；选课本身不受影响。
 */
@DisplayName("流量监控：总开关关闭")
@TestPropertySource(properties = "traffic.monitor.enabled=false")
class TrafficMonitorOffTests extends AbstractEnrollmentTest {

    @Autowired
    private TrafficMonitorService monitor;

    @Test
    @DisplayName("什么都不记，只有限流次数照旧累计；选课照常进行")
    void onlyLimitedCountsAreKept() {
        SelectBatch b = publishedBatch(2);
        User u = newUsers(1).get(0);

        assertThat(submitService.submit(u.getId(), GRADE, b.getId()).getStatus()).isEqualTo(EnrollResult.Status.DONE);
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        monitor.record(TrafficResult.LIMITED_USER, u.getId(), b.getId());

        assertThat(redis.hasKey("traffic:count:SUCCESS")).isFalse();
        assertThat(redis.keys("traffic:sec:*")).isEmpty();
        assertThat(redis.opsForValue().get("traffic:limited:user")).isEqualTo("1");

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(snap.isEnabled()).isFalse();
        assertThat(snap.getTotals().stream().filter(t -> t.type().equals("SUCCESS")).findFirst().orElseThrow().count())
                .isZero();
        assertThat(snap.getTotals().stream().filter(t -> t.type().equals("LIMITED_USER")).findFirst().orElseThrow().count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("文件日志子开关关闭：不输出日志")
    void noFileLogWhenSwitchOff() {
        ch.qos.logback.classic.Logger trafficLogger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("traffic");
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        trafficLogger.addAppender(captured);
        try {
            monitor.record(TrafficResult.SUCCESS, 1L, 1L);
            assertThat(captured.list).isEmpty();
        } finally {
            trafficLogger.detachAppender(captured);
        }
    }
}
