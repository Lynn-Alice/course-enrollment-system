package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.EnrollmentMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.BatchCacheService;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.service.EnrollmentService;
import edu.wzbc.enrollment.service.PreDeductResult;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.AvailableBatchVO;
import edu.wzbc.enrollment.vo.BatchSnapshot;
import edu.wzbc.enrollment.vo.EnrollResult;
import edu.wzbc.enrollment.vo.EnrollStatusVO;
import edu.wzbc.enrollment.vo.MyEnrollmentVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 学生选课。各保护层都有配置开关，全部关闭时就是"无保护版"：所有请求直接打到数据库。
 * 但"兜底层"始终开启：条件更新（stock > 0）加 (user_id, course_id) 唯一索引，所以不会超卖，也不会重复选课。
 * 缓存层只用在"可选课程"页面的读取上（listAvailable）；选课提交（enroll）永远用数据库里的准确数据。
 * 排队层的"预减库存"用在选课提交上（enroll）：先在 Redis 里抢名额，抢不到的当场拒绝，不再执行扣减名额和写入选课记录。
 * 排队模式（async）下，选课提交先走 enqueue：抢到名额只登记进队列，由消费者调用 persist 慢慢落库。
 */
@Service
public class EnrollmentServiceImpl extends ServiceImpl<EnrollmentMapper, Enrollment>
        implements EnrollmentService {

    @Autowired
    private SelectBatchMapper batchMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private BatchCacheService batchCacheService;

    @Autowired
    private BatchStockService batchStockService;

    @Autowired
    private EnrollQueueService queueService;

    @Autowired
    private TrafficQueueProperties queueProps;

    @Autowired
    private TrafficMonitorService monitor;

    @Override
    public List<AvailableBatchVO> listAvailable(Long userId, Integer grade) {
        if (grade == null) {
            return List.of();
        }

        // 本年级的课程和批次快照：同年级所有学生共用。缓存开关打开时来自 Redis，关闭时直接查库
        List<BatchSnapshot> snapshots = batchCacheService.listByGrade(grade);
        if (snapshots.isEmpty()) {
            return List.of();
        }

        // 这个学生已经选了哪些课：课程 id -> 批次 id。每个学生不一样，不缓存，每次现查
        Map<Long, Long> mine = this.list(new LambdaQueryWrapper<Enrollment>()
                        .eq(Enrollment::getUserId, userId))
                .stream().collect(Collectors.toMap(Enrollment::getCourseId, Enrollment::getBatchId));

        // 排队模式下，页面多看两样 Redis 里的东西：这个学生正在哪些批次上排队，以及各批次最新的剩余名额。
        // 数据库里的库存会落后于实际（落后多少取决于队列积压多少），所以余量以 Redis 为准；
        // Redis 里没有键、或者 Redis 出问题时，这两个 Map 是空的，页面自动回退到数据库里的值。
        Map<Long, String> queueStatus = Map.of();
        Map<Long, Integer> redisStock = Map.of();
        if (queueProps.isEnabled() && queueProps.isAsync()) {
            List<Long> batchIds = snapshots.stream().map(BatchSnapshot::getBatchId).toList();
            queueStatus = queueService.getStatuses(userId, batchIds);
            redisStock = batchStockService.getStocks(batchIds);
        }
        // 这个学生正在排队的课程：同一门课的其他批次也不让再选，免得排完队才发现已经选过
        Set<Long> queuedCourseIds = new HashSet<>();
        for (BatchSnapshot b : snapshots) {
            if (EnrollQueueService.STATUS_QUEUED.equals(queueStatus.get(b.getBatchId()))) {
                queuedCourseIds.add(b.getCourseId());
            }
        }

        LocalDateTime now = LocalDateTime.now();
        List<AvailableBatchVO> result = new ArrayList<>();
        for (BatchSnapshot b : snapshots) {
            AvailableBatchVO vo = new AvailableBatchVO();
            vo.setBatchId(b.getBatchId());
            vo.setCourseId(b.getCourseId());
            vo.setCourseName(b.getCourseName());
            vo.setTeacher(b.getTeacher());
            vo.setCredit(b.getCredit());
            vo.setRoundName(b.getRoundName());
            vo.setStartTime(b.getStartTime());
            vo.setEndTime(b.getEndTime());
            int stock = redisStock.getOrDefault(b.getBatchId(), b.getStock());
            vo.setStock(stock);
            vo.setCapacity(b.getCapacity());

            Long enrolledBatchId = mine.get(b.getCourseId());
            if (enrolledBatchId != null) {
                vo.setStatusText(enrolledBatchId.equals(b.getBatchId()) ? "已选" : "本课程已选");
            } else if (EnrollQueueService.STATUS_QUEUED.equals(queueStatus.get(b.getBatchId()))) {
                vo.setStatusText("排队中");
                vo.setQueued(true);
            } else if (queuedCourseIds.contains(b.getCourseId())) {
                vo.setStatusText("本课程排队中");
            } else if (now.isBefore(b.getStartTime())) {
                vo.setStatusText("未开始");
            } else if (!now.isBefore(b.getEndTime())) {
                vo.setStatusText("已结束");
            } else if (stock <= 0) {
                vo.setStatusText("已满");
            } else {
                vo.setStatusText("进行中");
                vo.setCanEnroll(true);
            }
            result.add(vo);
        }
        return result;
    }

    @Override
    @Transactional   // 扣名额和写选课记录要么一起成功，要么一起回滚
    public String enroll(Long userId, Integer grade, Long batchId) {
        // 请求到达的时间。以后做流量监控和"公平性"指标时要用它
        LocalDateTime requestTime = LocalDateTime.now();

        SelectBatch batch = (batchId == null) ? null : batchMapper.selectById(batchId);
        Course course = (batch == null) ? null : courseMapper.selectById(batch.getCourseId());
        String openError = checkOpen(batch, course, grade, requestTime);
        if (openError != null) {
            monitor.record(TrafficResult.REJECTED, userId, batchId);
            return openError;
        }

        // 预减库存（排队层）：在 Redis 里原子地抢名额。已满的请求在这里返回，不再扣减和写库（但仍在本方法的事务内）。
        // 开关关闭、Redis 里没有这个批次的名额键、Redis 出问题时，结果是 SKIPPED，直接走下面的数据库流程。
        PreDeductResult pre = batchStockService.tryDeduct(batchId, userId);
        if (pre == PreDeductResult.SOLD_OUT) {
            monitor.record(TrafficResult.SOLD_OUT, userId, batchId);
            return "名额已满";
        }
        if (pre == PreDeductResult.DUPLICATE) {
            monitor.record(TrafficResult.DUPLICATE, userId, batchId);
            return "你已经选过《" + course.getName() + "》了";
        }
        // succeeded 记录"这次选课是否真的成功了"。抢到名额之后，只要最后没有成功提交（校验没过、名额已满、
        // 重复、外键冲突、抛异常、提交失败），事务结束时就把 Redis 里预扣的名额还回去。
        AtomicBoolean succeeded = new AtomicBoolean(false);
        if (pre == PreDeductResult.SUCCESS) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED || !succeeded.get()) {
                        batchStockService.release(batchId, userId);
                    }
                }
            });
        }

        SaveOutcome outcome = saveEnrollment(userId, course, batchId, requestTime);
        if (outcome.error() == null) {
            succeeded.set(true);
            // 成功要等事务真的提交了才算；提交失败按"其他校验不通过"记
            registerMonitorAfterCompletion(userId, batchId);
        } else {
            monitor.record(outcome.kind(), userId, batchId);
        }
        return outcome.error();
    }

    @Override
    public EnrollResult enqueue(Long userId, Integer grade, Long batchId) {
        LocalDateTime requestTime = LocalDateTime.now();

        SelectBatch batch = (batchId == null) ? null : batchMapper.selectById(batchId);
        Course course = (batch == null) ? null : courseMapper.selectById(batch.getCourseId());
        String openError = checkOpen(batch, course, grade, requestTime);
        if (openError != null) {
            monitor.record(TrafficResult.REJECTED, userId, batchId);
            return EnrollResult.failed(openError);
        }

        // 在 Redis 里原子地抢名额并入队，不写数据库
        PreDeductResult r = queueService.tryEnqueue(batchId, userId);
        return switch (r) {
            case SUCCESS -> {
                monitor.record(TrafficResult.QUEUED, userId, batchId);
                yield EnrollResult.queued();
            }
            case SOLD_OUT -> {
                monitor.record(TrafficResult.SOLD_OUT, userId, batchId);
                yield EnrollResult.failed("名额已满");
            }
            case DUPLICATE -> {
                // 已经抢到过名额：如果还在排队，就继续告诉他"排队中"（比如他连点了两次），否则就是已经选上了
                String status = queueService.getStatus(userId, batchId);
                if (EnrollQueueService.STATUS_QUEUED.equals(status)) {
                    monitor.record(TrafficResult.QUEUED, userId, batchId);
                    yield EnrollResult.queued();
                }
                monitor.record(TrafficResult.DUPLICATE, userId, batchId);
                yield EnrollResult.failed("你已经选过《" + course.getName() + "》了");
            }
            case SKIPPED -> EnrollResult.skipped();
        };
    }

    @Override
    @Transactional   // 扣名额和写选课记录要么一起成功，要么一起回滚
    public String persist(Long userId, Long batchId, LocalDateTime requestTime) {
        // 排队期间管理员可能改动过课程，落库前再确认一次：批次还在，课程仍是已发布
        SelectBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            return "该批次不存在，可能已被删除";
        }
        Course course = courseMapper.selectById(batch.getCourseId());
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            return "这门课已经取消发布，选课没有成功";
        }
        return saveEnrollment(userId, course, batchId, requestTime).error();
    }

    @Override
    public EnrollStatusVO queryStatus(Long userId, Long batchId) {
        String raw = (batchId == null) ? null : queueService.getStatus(userId, batchId);
        if (EnrollQueueService.STATUS_QUEUED.equals(raw)) {
            return EnrollStatusVO.queued(queueService.size());
        }
        if (EnrollQueueService.STATUS_SUCCESS.equals(raw)) {
            return EnrollStatusVO.success();
        }
        if (raw != null && raw.startsWith(EnrollQueueService.STATUS_FAILED_PREFIX)) {
            return EnrollStatusVO.failed(raw.substring(EnrollQueueService.STATUS_FAILED_PREFIX.length()));
        }

        // Redis 里没有记录：以数据库为准。已经选上了，就是成功；排队记录只是加速，不能因为它过期了就说"没找到"
        if (batchId != null) {
            long selected = this.count(new LambdaQueryWrapper<Enrollment>()
                    .eq(Enrollment::getUserId, userId)
                    .eq(Enrollment::getBatchId, batchId));
            if (selected > 0) {
                return EnrollStatusVO.success();
            }
        }
        return EnrollStatusVO.none();
    }

    @Override
    public String batchTitle(Long batchId, Integer grade) {
        SelectBatch batch = (batchId == null) ? null : batchMapper.selectById(batchId);
        if (batch == null || grade == null || !grade.equals(batch.getGrade())) {
            return null;
        }
        Course course = courseMapper.selectById(batch.getCourseId());
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            return null;
        }
        return "《" + course.getName() + "》（" + batch.getRoundName() + "）";
    }

    /** 校验这个批次现在能不能选：批次存在、课程已发布、年级对得上、在开放时间内。可以选返回 null，否则返回原因 */
    private String checkOpen(SelectBatch batch, Course course, Integer grade, LocalDateTime requestTime) {
        if (batch == null) {
            return "该批次不存在，可能已被删除";
        }
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            return "这门课还没有发布，或者已经取消发布";
        }
        if (grade == null || !grade.equals(batch.getGrade())) {
            return "这个批次只对 " + batch.getGrade() + " 级开放";
        }
        if (requestTime.isBefore(batch.getStartTime())) {
            return "选课还没有开始";
        }
        if (!requestTime.isBefore(batch.getEndTime())) {
            return "选课已经结束";
        }
        return null;
    }

    /**
     * 保存结果：error 为 null 表示成功，否则是失败原因；kind 是失败时对应的统计类型（成功时不用）。
     * 统计类型在产生结果的地方直接给出，不用去解析中文提示文字。
     */
    private record SaveOutcome(String error, TrafficResult kind) {
        static SaveOutcome ok() {
            return new SaveOutcome(null, null);
        }

        static SaveOutcome fail(String error, TrafficResult kind) {
            return new SaveOutcome(error, kind);
        }
    }

    /** 事务结束后再记统计：提交成功记 SUCCESS，没提交成功（回滚、提交失败）记 REJECTED */
    private void registerMonitorAfterCompletion(Long userId, Long batchId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                monitor.record(status == STATUS_COMMITTED ? TrafficResult.SUCCESS : TrafficResult.REJECTED,
                        userId, batchId);
            }
        });
    }

    /**
     * 真正写数据库的那一段：查有没有选过、扣名额、写选课记录。必须在事务里调用。
     * enroll（同步）和 persist（消费者）共用它。
     */
    private SaveOutcome saveEnrollment(Long userId, Course course, Long batchId, LocalDateTime requestTime) {
        // 先查一下有没有选过，给用户一个看得懂的提示；真正的防重复靠下面的唯一索引
        long selected = this.count(new LambdaQueryWrapper<Enrollment>()
                .eq(Enrollment::getUserId, userId)
                .eq(Enrollment::getCourseId, course.getId()));
        if (selected > 0) {
            return SaveOutcome.fail("你已经选过《" + course.getName() + "》了", TrafficResult.DUPLICATE);
        }

        // 兜底：数据库原子地判断 stock > 0 并减 1
        if (batchMapper.decreaseStock(batchId) == 0) {
            return SaveOutcome.fail("名额已满", TrafficResult.SOLD_OUT);
        }

        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setCourseId(course.getId());
        e.setBatchId(batchId);
        e.setRequestTime(requestTime);
        e.setFinishTime(LocalDateTime.now());
        try {
            this.save(e);
        } catch (DuplicateKeyException ex) {
            // 同一个学生同时点了两次：唯一索引拦下第二次，刚才扣掉的名额要还回去
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return SaveOutcome.fail("你已经选过《" + course.getName() + "》了", TrafficResult.DUPLICATE);
        } catch (DataIntegrityViolationException ex) {
            // 比如课程或批次在这一瞬间被删了：外键拒绝，名额同样要还回去
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return SaveOutcome.fail("选课失败，课程信息刚刚被改动过，请刷新页面后重试", TrafficResult.REJECTED);
        }
        return SaveOutcome.ok();
    }

    @Override
    public List<MyEnrollmentVO> listMine(Long userId) {
        List<Enrollment> list = this.list(new LambdaQueryWrapper<Enrollment>()
                .eq(Enrollment::getUserId, userId)
                .orderByDesc(Enrollment::getFinishTime));
        if (list.isEmpty()) {
            return List.of();
        }

        List<Long> courseIds = list.stream().map(Enrollment::getCourseId).toList();
        List<Long> batchIds = list.stream().map(Enrollment::getBatchId).toList();
        Map<Long, Course> courses = courseMapper
                .selectList(new LambdaQueryWrapper<Course>().in(Course::getId, courseIds))
                .stream().collect(Collectors.toMap(Course::getId, Function.identity()));
        Map<Long, SelectBatch> batches = batchMapper
                .selectList(new LambdaQueryWrapper<SelectBatch>().in(SelectBatch::getId, batchIds))
                .stream().collect(Collectors.toMap(SelectBatch::getId, Function.identity()));

        List<MyEnrollmentVO> result = new ArrayList<>();
        for (Enrollment e : list) {
            Course c = courses.get(e.getCourseId());
            SelectBatch b = batches.get(e.getBatchId());

            MyEnrollmentVO vo = new MyEnrollmentVO();
            vo.setEnrollmentId(e.getId());
            vo.setCourseName(c == null ? "（课程已不存在）" : c.getName());
            vo.setTeacher(c == null ? "" : c.getTeacher());
            vo.setCredit(c == null ? null : c.getCredit());
            vo.setRoundName(b == null ? "" : b.getRoundName());
            vo.setFinishTime(e.getFinishTime());
            result.add(vo);
        }
        return result;
    }
}
