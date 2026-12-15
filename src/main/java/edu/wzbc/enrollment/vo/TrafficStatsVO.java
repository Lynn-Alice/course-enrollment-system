package edu.wzbc.enrollment.vo;

import lombok.Getter;

import java.util.List;
import java.util.Map;

/**
 * 管理端流量监控页每秒轮询拿到的数据（类，会被转成 JSON）。
 * 里面的 Total、Second、BatchRow 是嵌套的记录类（record）。
 */
@Getter
public class TrafficStatsVO {

    /** 监控总开关是否打开（关闭时只有限流次数在累计） */
    private final boolean enabled;

    /** 文件日志子开关是否打开 */
    private final boolean fileLogEnabled;

    /** 服务器当前时间（毫秒），页面用它显示"数据时间" */
    private final long serverTime;

    /** 选课队列里现在还有多少个任务 */
    private final long queueLength;

    /** 各结果类型的累计次数 */
    private final List<Total> totals;

    /** 最近 60 秒，每秒的请求数（从旧到新，最后一个是当前这一秒） */
    private final List<Second> seconds;

    /** 已发布课程的各批次：数据库库存和 Redis 库存 */
    private final List<BatchRow> batches;

    public TrafficStatsVO(boolean enabled, boolean fileLogEnabled, long serverTime, long queueLength,
                          List<Total> totals, List<Second> seconds, List<BatchRow> batches) {
        this.enabled = enabled;
        this.fileLogEnabled = fileLogEnabled;
        this.serverTime = serverTime;
        this.queueLength = queueLength;
        this.totals = totals;
        this.seconds = seconds;
        this.batches = batches;
    }

    /** 一种结果的累计次数。request 为 false 表示是排队落库的结果 */
    public record Total(String type, String label, boolean request, long count) {
    }

    /** 某一秒的请求数：epochSecond 是这一秒的时间（秒），counts 是各结果类型在这一秒的次数，total 是它们的和 */
    public record Second(long epochSecond, long total, Map<String, Long> counts) {
    }

    /** 一个批次一行：redisStock 为 null 表示 Redis 里没有这个批次的库存（排队层关闭，或还没预热） */
    public record BatchRow(Long batchId, String title, Integer grade, Integer capacity,
                           Integer dbStock, Integer redisStock) {
    }
}
