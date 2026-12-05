package edu.wzbc.enrollment.service;

import edu.wzbc.enrollment.vo.BatchSnapshot;

import java.util.List;

/**
 * "可选课程"数据的缓存层：按年级缓存已发布课程的批次快照。
 */
public interface BatchCacheService {

    /**
     * 某个年级能看到的所有批次（只含已发布的课程），带课程信息和余量。
     * 缓存开关打开时先查 Redis，没有再查库并放进 Redis；关闭时每次都查库。
     */
    List<BatchSnapshot> listByGrade(Integer grade);

    /**
     * 清空所有年级的缓存。管理端改了课程或批次之后调用，让学生马上看到最新内容。
     * （学生选课成功时不调用：那样每次选课都清缓存，缓存就失去意义了，余量靠过期时间自动刷新。）
     */
    void evictAll();
}
