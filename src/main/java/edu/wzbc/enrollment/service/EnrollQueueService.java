package edu.wzbc.enrollment.service;

import edu.wzbc.enrollment.vo.EnrollTask;

import java.util.List;
import java.util.Map;

/**
 * 选课队列：抢到名额的请求先登记在这里，由消费者慢慢落库。
 * Redis 里的三样东西：
 *   enroll:queue                    队列（List），先进先出
 *   enroll:status:{学生id}:{批次id}  这个学生的排队状态，过期自动消失
 * Redis 只是加速手段：出问题时 tryEnqueue 返回 SKIPPED，请求改走同步的数据库流程。
 * 总开关（traffic.queue.enabled）关闭时，下面的方法都什么也不做。
 */
public interface EnrollQueueService {

    /** 排队状态：已受理，正在排队 */
    String STATUS_QUEUED = "QUEUED";

    /** 排队状态：已经落库，选课成功 */
    String STATUS_SUCCESS = "SUCCESS";

    /** 排队状态：选课失败，冒号后面是原因，例如 "FAILED:你已经选过《xxx》了" */
    String STATUS_FAILED_PREFIX = "FAILED:";

    /**
     * 抢名额并入队，Redis 里原子地一次完成：预减库存、记入已抢集合、进队列、把状态设成 QUEUED。
     * 返回 SUCCESS（已入队）、SOLD_OUT、DUPLICATE（这个学生已经抢到过）、SKIPPED（没预热或 Redis 出问题）。
     */
    PreDeductResult tryEnqueue(Long batchId, Long userId);

    /** 从队列里取出最多 max 个任务，最早入队的排最前面 */
    List<EnrollTask> poll(int max);

    /** 记录：这个学生在这个批次上选课成功 */
    void markSuccess(Long userId, Long batchId);

    /** 记录：这个学生在这个批次上选课失败，以及原因 */
    void markFailed(Long userId, Long batchId, String reason);

    /** 取排队状态的原始文本（QUEUED、SUCCESS、FAILED:原因）；没有记录、已过期或 Redis 出问题时返回 null */
    String getStatus(Long userId, Long batchId);

    /**
     * 一次取这个学生在多个批次上的排队状态（原始文本）。没有记录的批次不在结果里；
     * 总开关关闭或 Redis 出问题时返回空 Map。
     */
    Map<Long, String> getStatuses(Long userId, List<Long> batchIds);

    /** 队列里现在还有多少个任务 */
    long size();

    /** 清空队列和所有排队状态（启动时用：重启前没处理完的请求直接丢弃） */
    void clearAll();
}
