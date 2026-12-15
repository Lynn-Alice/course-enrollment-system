package edu.wzbc.enrollment;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.security.LoginUser;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 流量监控（监控总开关和文件日志都打开，排队层同步模式）：统计服务、各选课结果的统计点、文件日志、监控页的权限和接口。
 * 页面上的显示效果（柱状图、表格）没法在这里测，要在浏览器里看。
 */
@DisplayName("流量监控（统计服务、统计点、文件日志、监控页）")
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "traffic.monitor.enabled=true",
        "traffic.monitor.file-log-enabled=true"
})
class TrafficMonitorTests extends AbstractEnrollmentTest {

    @Autowired
    private TrafficMonitorService monitor;

    @Autowired
    private MockMvc mockMvc;

    // ==================== 统计服务 ====================

    @Test
    @DisplayName("记录结果：累计数正确，每秒统计只包含请求到达时的结果（排队落库的结果不进每秒统计）")
    void recordsTotalsAndPerSecond() {
        for (int i = 0; i < 3; i++) {
            monitor.record(TrafficResult.SUCCESS, 1L, 1L);
        }
        monitor.record(TrafficResult.SOLD_OUT, 2L, 1L);
        monitor.record(TrafficResult.SOLD_OUT, 3L, 1L);
        monitor.record(TrafficResult.PERSISTED_OK, 1L, 1L);

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, TrafficResult.SUCCESS)).isEqualTo(3);
        assertThat(total(snap, TrafficResult.SOLD_OUT)).isEqualTo(2);
        assertThat(total(snap, TrafficResult.PERSISTED_OK)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.QUEUED)).isZero();

        assertThat(snap.getSeconds()).hasSize(60);
        assertThat(snap.getSeconds().stream().mapToLong(TrafficStatsVO.Second::total).sum()).isEqualTo(5);
        long successInSeconds = snap.getSeconds().stream()
                .mapToLong(s -> s.counts().getOrDefault("SUCCESS", 0L)).sum();
        assertThat(successInSeconds).isEqualTo(3);
        // 最后一个是当前这一秒，时间递增
        assertThat(snap.getSeconds().get(59).epochSecond()).isGreaterThan(snap.getSeconds().get(0).epochSecond());
    }

    @Test
    @DisplayName("个人限流、全局限流沿用原有的 Redis 键（traffic:limited:user / traffic:limited:global）")
    void limitedResultsUseLegacyKeys() {
        monitor.record(TrafficResult.LIMITED_USER, 1L, null);
        monitor.record(TrafficResult.LIMITED_GLOBAL, 1L, null);
        monitor.record(TrafficResult.LIMITED_GLOBAL, 2L, null);

        assertThat(redis.opsForValue().get("traffic:limited:user")).isEqualTo("1");
        assertThat(redis.opsForValue().get("traffic:limited:global")).isEqualTo("2");
        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, TrafficResult.LIMITED_USER)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.LIMITED_GLOBAL)).isEqualTo(2);
    }

    @Test
    @DisplayName("清零：累计数、每秒统计和限流计数都归零")
    void resetClearsEverything() {
        monitor.record(TrafficResult.SUCCESS, 1L, 1L);
        monitor.record(TrafficResult.LIMITED_USER, 1L, null);
        assertThat(monitor.reset()).isTrue();

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(snap.getTotals()).allMatch(t -> t.count() == 0);
        assertThat(snap.getSeconds()).allMatch(s -> s.total() == 0);
        assertThat(redis.hasKey("traffic:limited:user")).isFalse();
    }

    // ==================== 选课流程里的统计点 ====================

    @Test
    @DisplayName("同步选课（预减库存开着）：成功、名额已满、重复、其他校验不通过，各记一次")
    void submitRecordsEachOutcome() {
        SelectBatch b = publishedBatch(2);
        List<User> users = newUsers(3);

        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 成功
        submitService.submit(users.get(1).getId(), GRADE, b.getId());   // 成功
        submitService.submit(users.get(2).getId(), GRADE, b.getId());   // 名额已满（Redis 预减就拒绝）
        submitService.submit(users.get(0).getId(), GRADE, b.getId());   // 重复选课
        submitService.submit(users.get(0).getId(), GRADE, 999999L);     // 批次不存在

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, TrafficResult.SUCCESS)).isEqualTo(2);
        assertThat(total(snap, TrafficResult.SOLD_OUT)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.DUPLICATE)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.REJECTED)).isEqualTo(1);
        assertThat(total(snap, TrafficResult.QUEUED)).isZero();
        assertThat(snap.getSeconds().stream().mapToLong(TrafficStatsVO.Second::total).sum()).isEqualTo(5);
    }

    @Test
    @DisplayName("200 人抢 50 个名额：成功恰好 50 次，其余全部是名额已满，统计和实际一致")
    void concurrentEnrollStatsMatchReality() throws Exception {
        SelectBatch b = publishedBatch(50);
        List<Long> ids = newUsers(200).stream().map(User::getId).toList();

        enrollConcurrently(ids, b.getId());

        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, TrafficResult.SUCCESS)).isEqualTo(dbEnrollments(b.getId())).isEqualTo(50);
        assertThat(total(snap, TrafficResult.SOLD_OUT)).isEqualTo(150);
    }

    @Test
    @DisplayName("批次库存：同时给出数据库库存和 Redis 库存，选课后一起减少")
    void snapshotShowsBatchStocks() {
        SelectBatch b = publishedBatch(5);
        User u = newUsers(1).get(0);

        TrafficStatsVO before = monitor.snapshot();
        assertThat(before.getBatches()).hasSize(1);
        TrafficStatsVO.BatchRow row = before.getBatches().get(0);
        assertThat(row.batchId()).isEqualTo(b.getId());
        assertThat(row.capacity()).isEqualTo(5);
        assertThat(row.dbStock()).isEqualTo(5);
        assertThat(row.redisStock()).isEqualTo(5);

        submitService.submit(u.getId(), GRADE, b.getId());

        TrafficStatsVO.BatchRow after = monitor.snapshot().getBatches().get(0);
        assertThat(after.dbStock()).isEqualTo(4);
        assertThat(after.redisStock()).isEqualTo(4);
    }

    @Test
    @DisplayName("草稿课程的批次不出现在监控页的批次列表里")
    void draftBatchesAreNotListed() {
        SelectBatch b = newBatch(newCourse(0).getId(), 5);   // 草稿课程
        assertThat(b.getId()).isNotNull();

        assertThat(monitor.snapshot().getBatches()).isEmpty();
    }

    // ==================== 文件日志 ====================

    @Test
    @DisplayName("文件日志：每个结果一行（学生 id、批次 id、结果），没有批次时写 -，并真的写进 traffic.log")
    void fileLogWritesOneLinePerResult() throws Exception {
        ch.qos.logback.classic.Logger trafficLogger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("traffic");
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        trafficLogger.addAppender(captured);
        long uniqueBatchId = System.nanoTime();
        try {
            monitor.record(TrafficResult.SUCCESS, 7L, uniqueBatchId);
            monitor.record(TrafficResult.LIMITED_USER, 7L, null);

            assertThat(captured.list).extracting(ILoggingEvent::getFormattedMessage)
                    .containsExactly("userId=7 batchId=" + uniqueBatchId + " result=SUCCESS",
                            "userId=7 batchId=- result=LIMITED_USER");
        } finally {
            trafficLogger.detachAppender(captured);
        }

        // 文件是异步写的，等一会儿再看；文件日志目录在 application-test.yml 里指向 target/test-logs
        Path file = Path.of("target/test-logs/traffic.log");
        waitUntil(() -> fileContains(file, "userId=7 batchId=" + uniqueBatchId + " result=SUCCESS"), 5);
    }

    private boolean fileContains(Path file, String text) {
        try {
            return Files.exists(file) && Files.readString(file).contains(text);
        } catch (IOException e) {
            return false;
        }
    }

    // ==================== 监控页：权限和接口 ====================

    @Test
    @DisplayName("管理员能打开监控页，页面模板是 admin/traffic")
    void adminCanOpenPage() throws Exception {
        mockMvc.perform(get("/admin/traffic").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/traffic"));
    }

    @Test
    @DisplayName("学生访问监控页、统计接口、清零都是 403")
    void studentIsForbidden() throws Exception {
        mockMvc.perform(get("/admin/traffic").with(user(student())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/traffic/stats").with(user(student())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/traffic/reset").with(user(student())).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("没登录：被重定向到登录页")
    void anonymousIsRedirected() throws Exception {
        mockMvc.perform(get("/admin/traffic"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/admin/traffic/stats"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("统计接口返回 JSON：开关状态、9 种累计数、60 秒、批次库存")
    void statsEndpointReturnsJson() throws Exception {
        SelectBatch b = publishedBatch(5);
        monitor.record(TrafficResult.SUCCESS, 1L, b.getId());

        mockMvc.perform(get("/admin/traffic/stats").with(user(admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.fileLogEnabled").value(true))
                .andExpect(jsonPath("$.totals.length()").value(TrafficResult.values().length))
                .andExpect(jsonPath("$.totals[?(@.type == 'SUCCESS')].count").value(1))
                .andExpect(jsonPath("$.seconds.length()").value(60))
                .andExpect(jsonPath("$.batches.length()").value(1))
                .andExpect(jsonPath("$.batches[0].redisStock").value(5));
    }

    @Test
    @DisplayName("清零：需要 CSRF 令牌；管理员 POST 后重定向回监控页并提示，统计归零")
    void resetEndpoint() throws Exception {
        monitor.record(TrafficResult.SUCCESS, 1L, 1L);

        // 没有 CSRF 令牌会被拒绝，数据不变
        mockMvc.perform(post("/admin/traffic/reset").with(user(admin())))
                .andExpect(status().isForbidden());
        assertThat(total(monitor.snapshot(), TrafficResult.SUCCESS)).isEqualTo(1);

        mockMvc.perform(post("/admin/traffic/reset").with(user(admin())).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/traffic"))
                .andExpect(flash().attributeExists("msg"));
        assertThat(total(monitor.snapshot(), TrafficResult.SUCCESS)).isZero();
    }

    // ==================== 小工具 ====================

    private long total(TrafficStatsVO snap, TrafficResult type) {
        return snap.getTotals().stream()
                .filter(t -> t.type().equals(type.name()))
                .findFirst().orElseThrow().count();
    }

    private LoginUser admin() {
        User u = new User();
        u.setId(1L);
        u.setStudentNo("admin");
        u.setName("管理员");
        u.setPassword("x");
        u.setRole(1);
        return new LoginUser(u);
    }

    private LoginUser student() {
        User u = new User();
        u.setId(2L);
        u.setStudentNo("T0");
        u.setName("测试学生");
        u.setPassword("x");
        u.setRole(0);
        u.setGrade(GRADE);
        return new LoginUser(u);
    }
}
