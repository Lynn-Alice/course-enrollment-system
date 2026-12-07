package edu.wzbc.enrollment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 排队层的配置，对应 application.yml 里的 traffic.queue。
 * 排队层包括：预减库存、选课队列、队列消费者、排队状态页。总开关关闭时，选课请求完全不碰 Redis 里的库存，就是"无保护版"。
 * 总开关打开后，async 子开关再决定抢到名额之后是"同步落库"还是"排队、由消费者异步落库"。
 */
@Data
@Component
@ConfigurationProperties(prefix = "traffic.queue")
public class TrafficQueueProperties {

    /** 总开关 */
    private boolean enabled = false;

    /**
     * 子开关，只在总开关打开时有效。
     * false：预减库存之后，在同一个请求里同步写数据库；
     * true：预减库存之后只登记进队列，马上返回"排队中"，由消费者按固定速度写数据库。
     */
    private boolean async = false;

    /** 消费者每隔多少毫秒取一批（上一批处理完之后再等这么久） */
    private int consumeIntervalMs = 100;

    /** 消费者每次最多取多少个。落库速度的上限大约是 consumeBatchSize × 1000 ÷ 间隔 */
    private int consumeBatchSize = 20;

    /** 排队状态记录在 Redis 里保留多少秒 */
    private int statusTtlSeconds = 600;
}
