package edu.wzbc.enrollment.service.impl;

/**
 * 排队层用到的 Redis 键名，集中放在一个地方，免得几个类里各写一份、写岔了。
 */
final class RedisKeys {

    /** 选课队列（List）：LPUSH 进，RPOP 出，先进先出 */
    static final String QUEUE = "enroll:queue";

    /** 排队状态键的前缀 */
    static final String STATUS_PREFIX = "enroll:status:";

    private RedisKeys() {
    }

    /** 批次剩余名额（数字） */
    static String stock(Long batchId) {
        return "batch:stock:" + batchId;
    }

    /** 批次已抢到名额的学生 id（集合） */
    static String enrolledSet(Long batchId) {
        return "enroll:set:" + batchId;
    }

    /** 某个学生在某个批次上的排队状态（文本：QUEUED、SUCCESS、FAILED:原因） */
    static String status(Long userId, Long batchId) {
        return STATUS_PREFIX + userId + ":" + batchId;
    }
}
