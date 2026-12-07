package edu.wzbc.enrollment.vo;

import lombok.Getter;

/**
 * 一次选课提交的结果。比"返回 null 或错误原因"多了一种状态：已受理，正在排队。
 */
@Getter
public class EnrollResult {

    public enum Status {
        /** 已经选上了（同步落库的结果） */
        DONE,
        /** 已受理，正在排队，结果要等消费者处理完才知道 */
        QUEUED,
        /** 失败，message 是原因 */
        FAILED,
        /** 内部使用：排队层帮不上忙（没预热或 Redis 出问题），需要改走同步流程。不会返回给页面 */
        SKIPPED
    }

    private final Status status;
    private final String message;

    private EnrollResult(Status status, String message) {
        this.status = status;
        this.message = message;
    }

    public static EnrollResult done() {
        return new EnrollResult(Status.DONE, null);
    }

    public static EnrollResult queued() {
        return new EnrollResult(Status.QUEUED, null);
    }

    public static EnrollResult failed(String message) {
        return new EnrollResult(Status.FAILED, message);
    }

    public static EnrollResult skipped() {
        return new EnrollResult(Status.SKIPPED, null);
    }
}
