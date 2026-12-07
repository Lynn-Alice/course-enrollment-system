package edu.wzbc.enrollment.service;

/**
 * 在 Redis 里"预减库存"的结果。
 */
public enum PreDeductResult {

    /** 抢到名额了：Redis 里库存已减 1，这个学生也记进了本批次的已抢集合 */
    SUCCESS,

    /** 名额已满：Redis 里的库存已经是 0，直接拒绝，不用再碰数据库 */
    SOLD_OUT,

    /** 这个学生已经抢到过本批次的名额了 */
    DUPLICATE,

    /**
     * 没有做预减：开关关闭、Redis 里没有这个批次的名额键（还没预热），或者 Redis 出问题了。
     * 这时直接走数据库流程，由兜底层（stock > 0 加唯一索引）把关。
     */
    SKIPPED
}
