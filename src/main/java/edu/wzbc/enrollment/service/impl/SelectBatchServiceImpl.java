package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.EnrollmentMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.BatchCacheService;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
public class SelectBatchServiceImpl extends ServiceImpl<SelectBatchMapper, SelectBatch>
        implements SelectBatchService {

    private static final List<String> ROUNDS = List.of("第一轮", "第二轮", "补选");
    private static final int MAX_CAPACITY = 2000;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private EnrollmentMapper enrollmentMapper;

    // 批次变了，学生端"可选课程"的缓存要清掉
    @Autowired
    private BatchCacheService batchCacheService;

    // 批次变了，Redis 里这个批次的名额键也要同步
    @Autowired
    private BatchStockService batchStockService;

    @Override
    public List<String> allowedRounds() {
        return ROUNDS;
    }

    @Override
    public List<Integer> selectableGrades() {
        int thisYear = LocalDate.now().getYear();
        List<Integer> grades = new ArrayList<>();
        for (int g = thisYear - 4; g <= thisYear; g++) {
            grades.add(g);
        }
        return grades;
    }

    @Override
    public String validate(SelectBatch b) {
        int thisYear = LocalDate.now().getYear();
        if (b.getGrade() == null) {
            return "请选择开放年级";
        }
        if (b.getGrade() < 2000 || b.getGrade() > thisYear) {
            return "开放年级应在 2000 到 " + thisYear + " 之间";
        }
        if (b.getRoundName() == null || !ROUNDS.contains(b.getRoundName())) {
            return "请选择轮次";
        }
        if (b.getStartTime() == null || b.getEndTime() == null) {
            return "请选择开始和结束时间";
        }
        if (!b.getEndTime().isAfter(b.getStartTime())) {
            return "结束时间必须晚于开始时间";
        }
        if (b.getCapacity() == null) {
            return "请填写名额";
        }
        if (b.getCapacity() < 1 || b.getCapacity() > MAX_CAPACITY) {
            return "名额应在 1 到 " + MAX_CAPACITY + " 之间";
        }
        return null;
    }

    @Override
    public String addBatch(SelectBatch b) {
        Course course = (b.getCourseId() == null) ? null : courseMapper.selectById(b.getCourseId());
        if (course == null) {
            return "所属课程不存在，可能已被删除";
        }
        String error = validate(b);
        if (error != null) {
            return error;
        }
        error = checkConflicts(b, null);
        if (error != null) {
            return error;
        }

        b.setId(null);                 // 不信任表单传来的 id
        b.setStock(b.getCapacity());   // 新批次：剩余名额 = 总名额
        try {
            this.save(b);
        } catch (DuplicateKeyException e) {
            // 两个人同时添加时，数据库唯一索引兜底
            return conflictMessage(b);
        }
        batchCacheService.evictAll();   // 如果这门课已发布，学生端要马上看到新批次
        if (Integer.valueOf(1).equals(course.getStatus())) {
            // 课程已发布：新批次的名额马上预热进 Redis（草稿课程等发布时再统一预热）
            batchStockService.warmUp(b.getId(), b.getStock());
        }
        return null;
    }

    @Override
    public String updateBatch(SelectBatch b) {
        if (b.getId() == null) {
            return "该批次不存在，可能已被删除";
        }
        SelectBatch old = this.getById(b.getId());
        if (old == null) {
            return "该批次不存在，可能已被删除";
        }
        b.setCourseId(old.getCourseId());   // 所属课程以数据库为准，不信任表单

        String error = validate(b);
        if (error != null) {
            return error;
        }

        // 已经有多少人选了这个批次
        long enrolled = enrollmentMapper.selectCount(
                new LambdaQueryWrapper<Enrollment>().eq(Enrollment::getBatchId, b.getId()));
        if (enrolled > 0 && (!old.getGrade().equals(b.getGrade())
                || !old.getRoundName().equals(b.getRoundName()))) {
            return "已有 " + enrolled + " 位学生选了这个批次，年级和轮次不能再修改";
        }
        if (b.getCapacity() < enrolled) {
            return "已有 " + enrolled + " 位学生选了这个批次，总名额不能小于 " + enrolled;
        }

        error = checkConflicts(b, b.getId());   // 排除自己
        if (error != null) {
            return error;
        }

        try {
            // 只更新这几项；剩余名额 = 总名额 - 已选人数，由代码算出来，不信任表单
            boolean updated = this.lambdaUpdate()
                    .eq(SelectBatch::getId, b.getId())
                    // 上面统计人数之后可能又有人选上，这里在写入的同时再检查一次：调整后的剩余名额不能小于 0
                    .apply("stock + ({0} - capacity) >= 0", b.getCapacity())
                    .set(SelectBatch::getGrade, b.getGrade())
                    .set(SelectBatch::getRoundName, b.getRoundName())
                    .set(SelectBatch::getStartTime, b.getStartTime())
                    .set(SelectBatch::getEndTime, b.getEndTime())
                    // 按总名额的差值调整剩余名额，不用之前统计的人数去覆盖。
                    // MySQL 按书写顺序执行 SET，这一行必须放在修改 capacity 之前
                    .setSql("stock = stock + ({0} - capacity)", b.getCapacity())
                    .set(SelectBatch::getCapacity, b.getCapacity())
                    .update();
            if (!updated) {
                long latest = enrollmentMapper.selectCount(
                        new LambdaQueryWrapper<Enrollment>().eq(Enrollment::getBatchId, b.getId()));
                return latest > b.getCapacity()
                        ? "已有 " + latest + " 位学生选了这个批次，总名额不能小于 " + latest
                        : "修改失败，这个批次刚刚被改动过，请刷新页面后重试";
            }
        } catch (DuplicateKeyException e) {
            return conflictMessage(b);
        }
        batchCacheService.evictAll();
        // Redis 里的库存按"总名额的变化量"调整，不直接覆盖，免得抹掉正在途中、还没落库的预扣
        batchStockService.adjust(b.getId(), b.getCapacity() - old.getCapacity());
        return null;
    }

    @Override
    @Transactional   // 删批次和"课程回草稿箱"要么一起成功，要么一起不做
    public String deleteBatch(Long id) {
        SelectBatch old = (id == null) ? null : this.getById(id);
        if (old == null) {
            return "该批次不存在，可能已被删除";
        }

        // 第一道防线：先数一数有多少人选了这个批次，给用户一个看得懂的提示
        long enrolled = enrollmentMapper.selectCount(
                new LambdaQueryWrapper<Enrollment>().eq(Enrollment::getBatchId, id));
        if (enrolled > 0) {
            return "已有 " + enrolled + " 位学生选了这个批次，不能删除";
        }

        try {
            this.removeById(id);
        } catch (DataIntegrityViolationException e) {
            // 第二道防线：检查之后、删除之前恰好有人选上了，数据库外键会拒绝这次删除
            return "该批次刚刚被学生选了，不能删除";
        }

        // 这门课的批次被删完了：自动取消发布，回到草稿箱，免得学生看到一门没有可选批次的课程
        long left = this.count(new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getCourseId, old.getCourseId()));
        if (left == 0) {
            courseMapper.update(null, new LambdaUpdateWrapper<Course>()
                    .eq(Course::getId, old.getCourseId())
                    .eq(Course::getStatus, 1)      // 只有已发布的课程才需要改
                    .set(Course::getStatus, 0));
        }
        // 注意：这里还在事务里，数据库还没提交。别的请求可能在"清缓存"和"提交"之间又把旧数据读进缓存，
        // 但缓存有过期时间（traffic.cache.ttl-seconds），最多旧几秒就会自己刷新。
        batchCacheService.evictAll();
        // 清掉 Redis 里这个批次的名额键。如果事务后来回滚了，键没了也没关系：
        // 没有键时选课会自动改走数据库，下次启动预热时还会重建
        batchStockService.remove(id);
        return null;
    }

    /**
     * 新增和修改共用的两条业务规则：
     * 1. 同一门课、同一年级、同一轮次只能有一个
     * 2. 同一门课、同一年级，时间段不能和已有批次重叠
     * excludeId 不为空时，排除这个批次自己（修改时用）
     */
    private String checkConflicts(SelectBatch b, Long excludeId) {
        LambdaQueryWrapper<SelectBatch> same = new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getCourseId, b.getCourseId())
                .eq(SelectBatch::getGrade, b.getGrade())
                .eq(SelectBatch::getRoundName, b.getRoundName());
        if (excludeId != null) {
            same.ne(SelectBatch::getId, excludeId);
        }
        if (this.count(same) > 0) {
            return conflictMessage(b);
        }

        // 两个时间段重叠：已有的开始 < 新的结束，并且 已有的结束 > 新的开始
        LambdaQueryWrapper<SelectBatch> overlap = new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getCourseId, b.getCourseId())
                .eq(SelectBatch::getGrade, b.getGrade())
                .lt(SelectBatch::getStartTime, b.getEndTime())
                .gt(SelectBatch::getEndTime, b.getStartTime());
        if (excludeId != null) {
            overlap.ne(SelectBatch::getId, excludeId);
        }
        if (this.count(overlap) > 0) {
            return "该年级的选课时间与已有批次重叠";
        }
        return null;
    }

    private String conflictMessage(SelectBatch b) {
        return b.getGrade() + " 级的“" + b.getRoundName() + "”已经存在";
    }
}