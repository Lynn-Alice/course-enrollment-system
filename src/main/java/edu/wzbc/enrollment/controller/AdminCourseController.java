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

import java.util.Map;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/admin/course")
public class AdminCourseController {

    @Autowired
    private CourseService courseService;

    @Autowired
    private SelectBatchService batchService;

    @GetMapping("/list")
    public String list(@RequestParam(defaultValue = "1") int pageNum, Model model) {
        Page<Course> page = courseService.page(
                new Page<>(pageNum, 5),
                new LambdaQueryWrapper<Course>().orderByAsc(Course::getId));

        // 一次查出所有批次，做成 编号 → 名称 的对照表
        Map<Long, String> batchNames = batchService.list().stream()
                .collect(Collectors.toMap(SelectBatch::getId, SelectBatch::getName));

        model.addAttribute("page", page);
        model.addAttribute("batchNames", batchNames);
        return "admin/course-list";
    }
}