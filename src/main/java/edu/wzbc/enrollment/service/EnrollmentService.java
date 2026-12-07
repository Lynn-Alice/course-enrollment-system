package edu.wzbc.enrollment.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.vo.AvailableBatchVO;
import edu.wzbc.enrollment.vo.EnrollResult;
import edu.wzbc.enrollment.vo.MyEnrollmentVO;

import java.time.LocalDateTime;
import java.util.List;

public interface EnrollmentService extends IService<Enrollment> {

    /** 这个年级的学生能看到的批次（课程已发布），每个批次带着"现在能不能选"的状态 */
    List<AvailableBatchVO> listAvailable(Long userId, Integer grade);

    /** 选课：成功返回 null，失败返回原因。学生身份和年级由登录信息提供，不信任页面传来的值 */
    String enroll(Long userId, Integer grade, Long batchId);

    /**
     * 排队模式的受理：校验通过后在 Redis 里抢名额并入队，不写数据库。
     * 返回 QUEUED（已入队，或者这个学生本来就在排队）、FAILED（附原因），
     * 或者 SKIPPED（没预热或 Redis 出问题，排不了队，调用方应该改走 enroll）。
     */
    EnrollResult enqueue(Long userId, Integer grade, Long batchId);

    /**
     * 队列消费者调用：把已经抢到名额的请求真正落库（同一个事务里扣名额、写选课记录）。
     * requestTime 是当初抢到名额的时间，会写进 enrollment.request_time。成功返回 null，失败返回原因。
     */
    String persist(Long userId, Long batchId, LocalDateTime requestTime);

    /** 这个学生已经选上的课，最近选的排在前面 */
    List<MyEnrollmentVO> listMine(Long userId);
}
