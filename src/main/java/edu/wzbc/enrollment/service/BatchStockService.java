package edu.wzbc.enrollment.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 批次名额在 Redis 里的"预减库存"。
 * 每个批次在 Redis 里有两个键：
 *   batch:stock:{批次id}  剩余名额（数字）
 *   enroll:set:{批次id}   已经抢到名额的学生 id（集合），用来拦住同一个学生重复抢
 * Redis 只是加速手段，数据库永远是准的：Redis 里没有键、或者 Redis 出问题时，都放行给数据库兜底层处理。
 * 总开关（traffic.queue.enabled）关闭时，下面所有方法都什么也不做。
 */
public interface BatchStockService {

    /**
     * 抢名额：原子地"检查有没有预热、是不是重复、够不够，够就减 1 并记下这个学生"。
     */
    PreDeductResult tryDeduct(Long batchId, Long userId);

    /**
     * 把抢到的名额还回去：学生从已抢集合里移除，库存加 1。
     * 没抢到过（或者已经还过）的学生调用它不会产生任何效果，所以重复调用是安全的。
     */
    void release(Long batchId, Long userId);

    /**
     * 预热一个批次：库存设成 stock，已抢集合重置成 userIds（就是已经在数据库里选上了这个批次的学生）。
     * 会覆盖已有的键。
     */
    void warmUp(Long batchId, int stock, Collection<Long> userIds);

    /** 预热一个还没有人选的批次（发布课程、给已发布的课程新增批次时用） */
    void warmUp(Long batchId, int stock);

    /**
     * 管理员修改总名额后，把库存按差值调整（delta 可以是负数）。
     * 用"加减差值"而不是"直接设成新值"，是为了不抹掉正在途中、还没落库的预扣。
     * 这个批次在 Redis 里没有键（课程是草稿）时什么也不做。
     */
    void adjust(Long batchId, int delta);

    /** 删掉一个批次在 Redis 里的两个键（取消发布课程、删除批次时用） */
    void remove(Long batchId);

    /**
     * 一次取多个批次在 Redis 里的剩余名额。Redis 里没有键的批次不在结果里；
     * 总开关关闭或 Redis 出问题时返回空 Map，调用方应该改用数据库里的值。
     */
    Map<Long, Integer> getStocks(List<Long> batchIds);
}
