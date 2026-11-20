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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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

    @GetMapping("/add")
    public String addPage(Model model) {
        model.addAttribute("course", new Course());
        return "admin/course-form";
    }

    @PostMapping("/save")
    public String save(Course course, Model model, RedirectAttributes ra) {
        String error = courseService.addDraft(course);
        if (error != null) {
            model.addAttribute("error", error);
            model.addAttribute("course", course);
            return "admin/course-form";
        }
        ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已保存为草稿");
        return "redirect:/admin/course/list?status=draft";
    }

    @GetMapping("/edit")
    public String editPage(@RequestParam Long id, Model model) {
        Course course = courseService.getById(id);
        if (course == null) {
            return "redirect:/admin/course/list";   // 课程不存在，回列表
        }
        model.addAttribute("course", course);
        return "admin/course-form";
    }

    @PostMapping("/update")
    public String update(Course course, Model model, RedirectAttributes ra) {
        String error = courseService.updateInfo(course);
        if (error != null) {
            model.addAttribute("error", error);
            model.addAttribute("course", course);   // 带着 id 回去，页面仍是"修改"状态
            return "admin/course-form";
        }
        ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已更新");
        return "redirect:/admin/course/list";
    }
}