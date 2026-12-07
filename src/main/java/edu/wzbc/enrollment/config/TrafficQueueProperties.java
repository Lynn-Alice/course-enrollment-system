package edu.wzbc.enrollment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 排队层的配置，对应 application.yml 里的 traffic.queue。
 * 排队层包括：预减库存、选课队列、队列消费者、排队状态页。总开关关闭时，选课请求完全不碰 Redis 里的库存，就是"无保护版"。
 */
@Data
@Component
@ConfigurationProperties(prefix = "traffic.queue")
public class TrafficQueueProperties {

    /** 总开关 */
    private boolean enabled = false;
}
