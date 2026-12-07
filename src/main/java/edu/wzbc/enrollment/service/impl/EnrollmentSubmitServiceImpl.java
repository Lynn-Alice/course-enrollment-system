package edu.wzbc.enrollment.service.impl;

import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.service.EnrollmentService;
import edu.wzbc.enrollment.service.EnrollmentSubmitService;
import edu.wzbc.enrollment.vo.EnrollResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class EnrollmentSubmitServiceImpl implements EnrollmentSubmitService {

    @Autowired
    private TrafficQueueProperties props;

    @Autowired
    private EnrollmentService enrollmentService;

    @Override
    public EnrollResult submit(Long userId, Integer grade, Long batchId) {
        // 排队模式：校验通过后在 Redis 里抢名额并入队，马上返回，不等数据库
        if (props.isEnabled() && props.isAsync()) {
            EnrollResult queued = enrollmentService.enqueue(userId, grade, batchId);
            if (queued.getStatus() != EnrollResult.Status.SKIPPED) {
                return queued;
            }
            // SKIPPED：没预热，或者 Redis 出问题了，排队帮不上忙，放行走下面的同步流程，由数据库兜底层把关
        }

        // 同步模式：在这一个请求里直接选课（预减库存开着时，enroll 里面会先在 Redis 里预减）
        String error = enrollmentService.enroll(userId, grade, batchId);
        return (error == null) ? EnrollResult.done() : EnrollResult.failed(error);
    }
}
