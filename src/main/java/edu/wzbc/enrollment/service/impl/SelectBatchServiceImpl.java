package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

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
        if (b.getCourseId() == null || courseMapper.selectById(b.getCourseId()) == null) {
            return "所属课程不存在，可能已被删除";
        }
        String error = validate(b);
        if (error != null) {
            return error;
        }

        // 同一门课、同一年级、同一轮次只能有一个
        long same = this.count(new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getCourseId, b.getCourseId())
                .eq(SelectBatch::getGrade, b.getGrade())
                .eq(SelectBatch::getRoundName, b.getRoundName()));
        if (same > 0) {
            return b.getGrade() + " 级的“" + b.getRoundName() + "”已经存在";
        }

        // 同一门课、同一年级，时间段不能和已有批次重叠：
        // 已有开始 < 新的结束，并且 已有结束 > 新的开始
        long overlap = this.count(new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getCourseId, b.getCourseId())
                .eq(SelectBatch::getGrade, b.getGrade())
                .lt(SelectBatch::getStartTime, b.getEndTime())
                .gt(SelectBatch::getEndTime, b.getStartTime()));
        if (overlap > 0) {
            return "该年级的选课时间与已有批次重叠";
        }

        b.setId(null);                 // 不信任表单传来的 id
        b.setStock(b.getCapacity());   // 新批次：剩余名额 = 总名额
        try {
            this.save(b);
        } catch (DuplicateKeyException e) {
            // 两个人同时添加时，数据库唯一索引兜底
            return b.getGrade() + " 级的“" + b.getRoundName() + "”已经存在";
        }
        return null;
    }
}