package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.CourseService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class CourseServiceImpl extends ServiceImpl<CourseMapper, Course>
        implements CourseService {

    // 表里学分的类型是 DECIMAL(2,1)，最大只能存 9.9
    private static final BigDecimal MAX_CREDIT = new BigDecimal("9.9");

    // 这里直接用 Mapper 数批次，不注入 SelectBatchService，避免两个 Service 互相依赖
    @Autowired
    private SelectBatchMapper batchMapper;

    @Override
    public String validate(Course c) {
        if (c.getName() == null || c.getName().isBlank()) {
            return "课程名称不能为空";
        }
        if (c.getName().length() > 100) {
            return "课程名称不能超过 100 个字";
        }
        if (c.getTeacher() == null || c.getTeacher().isBlank()) {
            return "任课教师不能为空";
        }
        if (c.getTeacher().length() > 50) {
            return "教师姓名不能超过 50 个字";
        }
        if (c.getCredit() == null) {
            return "请填写学分";
        }
        if (c.getCredit().signum() <= 0 || c.getCredit().compareTo(MAX_CREDIT) > 0) {
            return "学分应大于 0 且不超过 9.9";
        }
        if (c.getCredit().stripTrailingZeros().scale() > 1) {
            return "学分最多保留一位小数";
        }
        return null;
    }

    @Override
    public String addDraft(Course c) {
        trim(c);
        String error = validate(c);
        if (error != null) {
            return error;
        }
        if (existsSame(c, null)) {
            return "已存在同名且同一教师的课程";
        }
        c.setStatus(0);   // 0 草稿，由代码强制设置，不信任表单传来的值
        this.save(c);
        return null;
    }

    @Override
    public String updateInfo(Course c) {
        if (c.getId() == null || this.getById(c.getId()) == null) {
            return "该课程不存在，可能已被删除";
        }
        trim(c);
        String error = validate(c);
        if (error != null) {
            return error;
        }
        if (existsSame(c, c.getId())) {
            return "已存在同名且同一教师的课程";
        }
        // 只更新这三项，status 和 create_time 不动
        this.lambdaUpdate()
                .eq(Course::getId, c.getId())
                .set(Course::getName, c.getName())
                .set(Course::getTeacher, c.getTeacher())
                .set(Course::getCredit, c.getCredit())
                .update();
        return null;
    }

    @Override
    public String deleteCourse(Long id) {
        if (id == null || this.getById(id) == null) {
            return "该课程不存在，可能已被删除";
        }

        // 第一道防线：先数一数这门课下面有几个批次，给用户一个看得懂的提示
        long batches = batchMapper.selectCount(
                new LambdaQueryWrapper<SelectBatch>().eq(SelectBatch::getCourseId, id));
        if (batches > 0) {
            return "这门课下面还有 " + batches + " 个批次，请先删除它们再删除课程";
        }

        try {
            this.removeById(id);
        } catch (DataIntegrityViolationException e) {
            // 第二道防线：检查之后、删除之前恰好有人给它加了批次，数据库外键会拒绝这次删除
            return "这门课刚刚被添加了批次或选课记录，不能删除，请刷新页面后重试";
        }
        return null;
    }

    /** 去掉首尾空格，免得全是空格的名称混过去 */
    private void trim(Course c) {
        if (c.getName() != null) {
            c.setName(c.getName().trim());
        }
        if (c.getTeacher() != null) {
            c.setTeacher(c.getTeacher().trim());
        }
    }

    /** 是否已有同名同教师的课程；excludeId 不为空时，排除这个 id（编辑时排除自己） */
    private boolean existsSame(Course c, Long excludeId) {
        LambdaQueryWrapper<Course> w = new LambdaQueryWrapper<Course>()
                .eq(Course::getName, c.getName())
                .eq(Course::getTeacher, c.getTeacher());
        if (excludeId != null) {
            w.ne(Course::getId, excludeId);
        }
        return this.count(w) > 0;
    }
}