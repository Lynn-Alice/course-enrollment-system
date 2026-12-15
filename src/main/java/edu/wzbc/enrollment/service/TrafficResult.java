package edu.wzbc.enrollment.service;

/**
 * 流量监控统计的结果类型（枚举）。
 * 统计点放在"结果产生的地方"，不解析中文提示文字。
 * 前七种是"请求到达时得到的结果"，会进入累计数和最近 60 秒的每秒统计；
 * 后两种是排队模式下消费者落库的最终结果，只进累计数，不进每秒统计（否则同一个请求在排队受理和落库时会被算两次）。
 */
public enum TrafficResult {

    /** 同步模式下选课成功（事务提交之后才算） */
    SUCCESS("选课成功", true),
    /** 排队模式下已受理，正在排队 */
    QUEUED("已受理（排队中）", true),
    /** 名额已满 */
    SOLD_OUT("名额已满", true),
    /** 重复选课 */
    DUPLICATE("重复选课", true),
    /** 被单个学生限流拦下 */
    LIMITED_USER("个人限流", true),
    /** 被全局令牌桶拦下 */
    LIMITED_GLOBAL("全局限流", true),
    /** 其他校验不通过：批次不存在、未发布、年级不符、未开始、已结束、外键冲突等 */
    REJECTED("其他校验不通过", true),

    /** 排队模式下消费者落库成功 */
    PERSISTED_OK("排队落库成功", false),
    /** 排队模式下消费者落库失败（已满、重复、课程取消发布等） */
    PERSISTED_FAILED("排队落库失败", false);

    private final String label;
    private final boolean request;

    TrafficResult(String label, boolean request) {
        this.label = label;
        this.request = request;
    }

    /** 页面上显示的中文名 */
    public String getLabel() {
        return label;
    }

    /** 是否属于"请求到达时的结果"（true 会进每秒统计，false 是消费者落库的结果） */
    public boolean isRequest() {
        return request;
    }

    /** 是否是限流结果 */
    public boolean isLimited() {
        return this == LIMITED_USER || this == LIMITED_GLOBAL;
    }
}
