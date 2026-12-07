package edu.wzbc.enrollment.service;

import edu.wzbc.enrollment.vo.EnrollResult;

/**
 * 学生点"选课"之后的入口：按配置决定是"同步落库"还是"排队、异步落库"。
 * 它要通过代理去调用 EnrollmentService.enroll（@Transactional 才会生效），所以必须是单独的一个 Bean，
 * 不能把这段逻辑写进 EnrollmentServiceImpl 里自己调自己。
 */
public interface EnrollmentSubmitService {

    /**
     * 提交一次选课请求。学生身份和年级由登录信息提供，不信任页面传来的值。
     * 返回 DONE（已选上）、QUEUED（已受理，正在排队）或 FAILED（附原因）。
     */
    EnrollResult submit(Long userId, Integer grade, Long batchId);
}
