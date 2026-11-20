package edu.wzbc.enrollment.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.service.CourseService;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/course")
public class AdminCourseController {

    private static final int PAGE_SIZE = 5;

    @Autowired
    private CourseService courseService;

    @Autowired
    private SelectBatchService batchService;

    @GetMapping("/list")
    public String list(@RequestParam(defaultValue = "1") int pageNum,
                       @RequestParam(defaultValue = "all") String status,
                       Model model) {
        // 1. 按状态筛选
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<Course>().orderByAsc(Course::getId);
        String tab = "all";
        if ("published".equals(status)) {
            wrapper.eq(Course::getStatus, 1);
            tab = "published";
        } else if ("draft".equals(status)) {
            wrapper.eq(Course::getStatus, 0);
            tab = "draft";
        }
        Page<Course> page = courseService.page(new Page<>(pageNum, PAGE_SIZE), wrapper);

        // 2. 一次查出这一页所有课程的批次，再按课程分组：课程id -> 它的批次列表
        Map<Long, List<SelectBatch>> batchMap = new HashMap<>();
        List<Long> courseIds = page.getRecords().stream().map(Course::getId).toList();
        if (!courseIds.isEmpty()) {
            batchService.list(new LambdaQueryWrapper<SelectBatch>()
                            .in(SelectBatch::getCourseId, courseIds)
                            .orderByAsc(SelectBatch::getGrade)
                            .orderByAsc(SelectBatch::getStartTime))
                    .forEach(b -> batchMap.computeIfAbsent(b.getCourseId(), k -> new ArrayList<>()).add(b));
        }

        model.addAttribute("page", page);
        model.addAttribute("tab", tab);
        model.addAttribute("batchMap", batchMap);
        return "admin/course-list";
    }
}