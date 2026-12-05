package edu.wzbc.enrollment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 缓存层的配置，对应 application.yml 里的 traffic.cache。
 * 总开关关闭时，"可选课程"页面每次都直接查数据库，就是"无保护版"。
 */
@Data
@Component
@ConfigurationProperties(prefix = "traffic.cache")
public class TrafficCacheProperties {

    /** 总开关 */
    private boolean enabled = false;

    /** 缓存多少秒后自动过期。余量（stock）最多会比数据库"旧"这么久 */
    private int ttlSeconds = 2;
}
