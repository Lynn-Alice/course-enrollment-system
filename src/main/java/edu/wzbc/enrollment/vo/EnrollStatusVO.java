package edu.wzbc.enrollment.vo;

import lombok.Getter;

/**
 * 排队状态页轮询时拿到的结果：这个学生在某个批次上的选课现在怎么样了。会被转成 JSON 返回给页面。
 */
@Getter
public class EnrollStatusVO {

    /** 排队中 */
    public static final String QUEUED = "QUEUED";
    /** 选课成功 */
    public static final String SUCCESS = "SUCCESS";
    /** 选课失败，message 是原因 */
    public static final String FAILED = "FAILED";
    /** 没有找到任何记录（没排过队，或者排队记录已经过期、被清掉了，数据库里也没有选课记录） */
    public static final String NONE = "NONE";

    private final String state;
    private final String message;       // 只有失败时才有，是失败原因
    private final long queueLength;     // 只有排队中时才有意义：队列里现在一共有多少个请求

    private EnrollStatusVO(String state, String message, long queueLength) {
        this.state = state;
        this.message = message;
        this.queueLength = queueLength;
    }

    public static EnrollStatusVO queued(long queueLength) {
        return new EnrollStatusVO(QUEUED, null, queueLength);
    }

    public static EnrollStatusVO success() {
        return new EnrollStatusVO(SUCCESS, null, 0);
    }

    public static EnrollStatusVO failed(String message) {
        return new EnrollStatusVO(FAILED, message, 0);
    }

    public static EnrollStatusVO none() {
        return new EnrollStatusVO(NONE, null, 0);
    }
}
