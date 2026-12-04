package edu.wzbc.enrollment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 限流层的配置，对应 application.yml 里的 traffic.rate-limit。
 * 总开关关闭时，选课请求不经过限流，就是"无保护版"。
 */
@Data
@Component
@ConfigurationProperties(prefix = "traffic.rate-limit")
public class RateLimitProperties {

    /** 总开关 */
    private boolean enabled = false;

    /** 每个学生每秒最多几次选课请求 */
    private int perUserPerSecond = 2;

    /** 全局令牌桶：每秒补充多少个令牌，也就是平均每秒放行多少个选课请求 */
    private int globalPerSecond = 200;

    /** 全局令牌桶的容量，也就是允许的瞬间突发量 */
    private int globalCapacity = 200;
}
