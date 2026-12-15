package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排队层关闭时，名额已满和重复选课由数据库兜底层判断（不经过 Redis 预减），统计类型也要对。
 */
@DisplayName("流量监控：排队层关闭（数据库兜底路径）")
@TestPropertySource(properties = {"traffic.monitor.enabled=true", "traffic.queue.enabled=false"})
class TrafficMonitorDatabasePathTests extends AbstractEnrollmentTest {

    @Autowired
    private TrafficMonitorService monitor;

    @Test
    @DisplayName("成功、名额已满、重复选课：数据库路径上的统计类型正确，批次表里 Redis 库存为空")
    void databasePathOutcomes() {
        SelectBatch b = publishedBatch(1);
        List<User> users = newUsers(2);

        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 成功
        submitService.submit(users.get(1).getId(), GRADE, b.getId());   // 数据库兜底判断：名额已满
        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 数据库兜底判断：重复选课

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(count(snap, "SUCCESS")).isEqualTo(1);
        assertThat(count(snap, "SOLD_OUT")).isEqualTo(1);
        assertThat(count(snap, "DUPLICATE")).isEqualTo(1);
        assertThat(count(snap, "REJECTED")).isZero();

        assertThat(redisStock(b.getId())).isNull();   // 排队层关闭，Redis 里没有库存键
        assertThat(snap.getBatches()).hasSize(1);
        assertThat(snap.getBatches().get(0).redisStock()).isNull();
        assertThat(snap.getBatches().get(0).dbStock()).isZero();
    }

    private long count(TrafficStatsVO snap, String type) {
        return snap.getTotals().stream().filter(t -> t.type().equals(type)).findFirst().orElseThrow().count();
    }
}
