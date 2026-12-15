package edu.wzbc.enrollment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 流量监控的配置，对应 application.yml 里的 traffic.monitor。
 * 监控只统计、不拦截：Redis 出问题时只打 WARN，不影响选课。
 */
@Data
@Component
@ConfigurationProperties(prefix = "traffic.monitor")
public class TrafficMonitorProperties {

    /**
     * 监控总开关：打开后，每个选课结果会在 Redis 里累计，管理端监控页才有数据。
     * 注意：个人限流和全局限流的累计次数（traffic:limited:user、traffic:limited:global）不受这个开关影响，一直会记。
     */
    private boolean enabled = false;

    /**
     * 文件日志子开关，独立于上面的总开关：打开后，每个选课结果往 logs/traffic.log 追加一行
     * （时间到毫秒、学生 id、批次 id、结果）。正式压测时应关闭，避免磁盘写入干扰响应时间。
     */
    private boolean fileLogEnabled = false;
}
