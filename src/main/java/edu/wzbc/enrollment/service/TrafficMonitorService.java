package edu.wzbc.enrollment.service;

import edu.wzbc.enrollment.vo.TrafficStatsVO;

/**
 * 流量监控（接口）：统计每个选课请求的结果，供管理端监控页展示。
 * 数据放在 Redis 里（累计数、最近 60 秒每秒计数），不碰数据库；可选地再往 logs/traffic.log 写一行文件日志。
 * 监控只是旁观者：Redis 出问题时只打 WARN，不影响选课。
 */
public interface TrafficMonitorService {

    /**
     * 记一次结果。
     * - 监控总开关关闭时：什么也不记，只有限流结果照旧累计到 traffic:limited:user / traffic:limited:global；
     * - 文件日志子开关打开时：另外往 traffic 日志文件写一行（和总开关无关）。
     * batchId 可以为 null（例如限流时请求里没带批次）。这个方法不会抛异常。
     */
    void record(TrafficResult result, Long userId, Long batchId);

    /** 取当前的统计快照（管理端监控页每秒轮询一次） */
    TrafficStatsVO snapshot();

    /** 清零统计：各结果的累计数和每秒计数（含 traffic:limited:*）。不动库存、队列和排队状态。成功返回 true */
    boolean reset();
}
