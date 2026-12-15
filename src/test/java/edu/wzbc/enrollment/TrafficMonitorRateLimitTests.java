package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.security.LoginUser;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 限流过滤器和流量监控的衔接：请求走真实的 Spring Security 过滤器链（含限流过滤器），
 * 被限流的请求要记进监控的「个人限流」，并沿用 traffic:limited:user 这个键。
 * 个人限流用的是"每秒固定窗口"，几次请求如果恰好跨过整秒边界计数会重新开始，所以这里不假定具体被拦了几次，
 * 只检查"被重定向到 limited=user 的次数"和监控里的次数一致、并且至少有一次。
 */
@DisplayName("流量监控：限流过滤器的统计点（走真实过滤器链）")
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "traffic.monitor.enabled=true",
        "traffic.rate-limit.enabled=true",
        "traffic.rate-limit.per-user-per-second=1"
})
class TrafficMonitorRateLimitTests extends AbstractEnrollmentTest {

    @Autowired
    private TrafficMonitorService monitor;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("同一个学生连点选课：被限流的请求记入「个人限流」，选课记录不会超过一条")
    void limitedRequestsAreRecorded() throws Exception {
        SelectBatch b = publishedBatch(5);
        User u = newUsers(1).get(0);

        int limitedRedirects = 0;
        for (int i = 0; i < 6; i++) {
            String redirect = mockMvc.perform(post("/student/enroll")
                            // 真实的 Tomcat 里 servletPath 就是完整路径，限流过滤器靠它判断；MockMvc 默认是空字符串，要手动设置
                            .servletPath("/student/enroll")
                            .param("batchId", String.valueOf(b.getId()))
                            .with(user(new LoginUser(u)))
                            .with(csrf()))
                    .andReturn().getResponse().getRedirectedUrl();
            if ("/student/courses?limited=user".equals(redirect)) {
                limitedRedirects++;
            }
        }

        assertThat(limitedRedirects).isGreaterThanOrEqualTo(1);
        TrafficStatsVO snap = monitor.snapshot();
        assertThat(total(snap, "LIMITED_USER")).isEqualTo(limitedRedirects);
        assertThat(redis.opsForValue().get("traffic:limited:user")).isEqualTo(String.valueOf(limitedRedirects));
        assertThat(total(snap, "LIMITED_GLOBAL")).isZero();
        assertThat(dbEnrollments(b.getId())).isEqualTo(1);   // 放行的请求里只有一次真正选上，其余是重复
    }

    private long total(TrafficStatsVO snap, String type) {
        return snap.getTotals().stream().filter(t -> t.type().equals(type)).findFirst().orElseThrow().count();
    }
}
