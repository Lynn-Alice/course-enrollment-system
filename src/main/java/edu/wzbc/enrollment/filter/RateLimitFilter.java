package edu.wzbc.enrollment.filter;

import edu.wzbc.enrollment.config.RateLimitProperties;
import edu.wzbc.enrollment.security.LoginUser;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 限流过滤器：只盯着"提交选课"这一个请求（POST /student/enroll）。
 * 它被放进 Spring Security 的过滤器链里、授权检查之后，所以走到这里的一定是已登录的学生。
 * 两道关卡，先便宜后贵：
 *   1. 单个学生限流：同一个学生每秒最多 N 次（Redis 计数，键 rate:{学生id}）
 *   2. 全局令牌桶：整个系统每秒最多放行 M 个（Redis 令牌桶，键 rate:global）
 * 被拒绝的请求不会进入 Controller，更不会碰数据库。
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private static final String ENROLL_PATH = "/student/enroll";

    /**
     * 固定窗口计数：加 1，第一次加的时候设置过期时间。
     * 放在 Lua 脚本里让 Redis 一次执行完，避免"加了 1 但没来得及设置过期"导致键永远不消失。
     */
    private static final DefaultRedisScript<Long> USER_SCRIPT = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            if c == 1 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            return c
            """, Long.class);

    /**
     * 令牌桶：按流逝的时间补充令牌，不超过容量；有令牌就拿走一个并放行，没有就拒绝。
     * 时间用 Redis 自己的时钟，不受应用服务器时间影响。返回 1 放行，0 拒绝。
     */
    private static final DefaultRedisScript<Long> BUCKET_SCRIPT = new DefaultRedisScript<>("""
            local rate = tonumber(ARGV[1])
            local capacity = tonumber(ARGV[2])
            local t = redis.call('TIME')
            local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
            local data = redis.call('HMGET', KEYS[1], 'tokens', 'ts')
            local tokens = tonumber(data[1])
            local ts = tonumber(data[2])
            if tokens == nil then
                tokens = capacity
                ts = now
            end
            local delta = math.max(0, now - ts)
            tokens = math.min(capacity, tokens + delta * rate / 1000)
            local allowed = 0
            if tokens >= 1 then
                tokens = tokens - 1
                allowed = 1
            end
            redis.call('HSET', KEYS[1], 'tokens', tokens, 'ts', now)
            local ttl = 60000
            if rate > 0 then
                ttl = math.ceil(capacity / rate * 1000) + 1000
            end
            redis.call('PEXPIRE', KEYS[1], ttl)
            return allowed
            """, Long.class);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private RateLimitProperties props;

    @Autowired
    private TrafficMonitorService monitor;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 总开关关闭、不是 POST、不是选课接口，都直接放过
        return !props.isEnabled()
                || !"POST".equalsIgnoreCase(request.getMethod())
                || !ENROLL_PATH.equals(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth != null && auth.getPrincipal() instanceof LoginUser user)) {
            chain.doFilter(request, response);
            return;
        }

        String limitedBy = check(user.getId());
        if (limitedBy == null) {
            chain.doFilter(request, response);
            return;
        }

        // 被限流：不进 Controller，重定向回可选课程页，页面根据参数显示提示
        // 记入流量监控（累计次数沿用 traffic:limited:user / traffic:limited:global 两个键）
        monitor.record("user".equals(limitedBy) ? TrafficResult.LIMITED_USER : TrafficResult.LIMITED_GLOBAL,
                user.getId(), parseBatchId(request));
        response.sendRedirect(request.getContextPath() + "/student/courses?limited=" + limitedBy);
    }

    /** 返回 null 表示放行；"user" 表示被单个学生限流拦下；"global" 表示被全局令牌桶拦下 */
    private String check(Long userId) {
        try {
            // 第一关：单个学生，每秒最多 N 次
            Long times = redis.execute(USER_SCRIPT, List.of("rate:" + userId), "1");
            if (times != null && times > props.getPerUserPerSecond()) {
                return "user";
            }

            // 第二关：全局令牌桶
            Long allowed = redis.execute(BUCKET_SCRIPT, List.of("rate:global"),
                    String.valueOf(props.getGlobalPerSecond()),
                    String.valueOf(props.getGlobalCapacity()));
            if (allowed != null && allowed == 0) {
                return "global";
            }
        } catch (RuntimeException e) {
            // Redis 出了问题时放行：限流是保护手段，不能因为它自己坏了就让所有人都选不了课
            log.warn("限流检查失败（Redis 不可用？），本次请求放行：{}", e.toString());
        }
        return null;
    }

    /** 请求里带的批次 id，只用于文件日志；没带或格式不对返回 null，不影响限流 */
    private Long parseBatchId(HttpServletRequest request) {
        try {
            String text = request.getParameter("batchId");
            return (text == null) ? null : Long.valueOf(text.trim());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
