package edu.wzbc.enrollment.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.service.CourseService;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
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

/**
 * 原则：所有 POST 请求处理完，一律重定向到一个普通页面（GET）。
 * 这样刷新页面只会重新读取页面，不会把表单再提交一遍。
 * 出错提示和刚填的内容，放在一次性的"闪存属性"里，重定向后的第一次显示用掉就没了。
 */
@Controller
@RequestMapping("/admin/course")
@PreAuthorize("hasRole('ADMIN')")
public class AdminCourseController {

    private static final int PAGE_SIZE = 5;

    @Autowired
    private CourseService courseService;

    @Autowired
    private SelectBatchService batchService;

    // ---------- 课程列表 ----------

    @GetMapping("/list")
    public String list(@RequestParam(defaultValue = "1") int pageNum,
                       @RequestParam(defaultValue = "all") String status,
                       Model model) {
        fillList(model, pageNum, status);
        return "admin/course-list";
    }

    // ---------- 课程：新增 ----------

    @GetMapping("/add")
    public String addPage(Model model) {
        // 出错跳转回来时，闪存里带着刚填的内容；刷新之后闪存没了，这里就是一个空表单
        if (!model.containsAttribute("course")) {
            model.addAttribute("course", new Course());
        }
        return "admin/course-form";
    }

    @PostMapping("/save")
    public String save(Course course, RedirectAttributes ra) {
        String error = courseService.addDraft(course);
        if (error != null) {
            ra.addFlashAttribute("error", error);
            ra.addFlashAttribute("course", course);
            return "redirect:/admin/course/add";
        }
        ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已保存为草稿");
        return "redirect:/admin/course/list?status=draft";
    }

    // ---------- 课程：编辑 ----------

    @GetMapping("/edit")
    public String editPage(@RequestParam Long id, Model model) {
        // 有闪存内容（刚提交出错）就用它；没有就从数据库读原值
        if (!model.containsAttribute("course")) {
            Course course = courseService.getById(id);
            if (course == null) {
                return "redirect:/admin/course/list";
            }
            model.addAttribute("course", course);
        }
        return "admin/course-form";
    }

    @PostMapping("/update")
    public String update(Course course, RedirectAttributes ra) {
        if (course.getId() == null) {
            ra.addFlashAttribute("msg", "该课程不存在，可能已被删除");
            return "redirect:/admin/course/list";
        }
        String error = courseService.updateInfo(course);
        if (error != null) {
            ra.addFlashAttribute("error", error);
            ra.addFlashAttribute("course", course);
            return "redirect:/admin/course/edit?id=" + course.getId();
        }
        ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已更新");
        return "redirect:/admin/course/list";
    }

    // ---------- 课程：删除 ----------

    @PostMapping("/delete")
    public String deleteCourse(@RequestParam Long id,
                               @RequestParam(defaultValue = "all") String returnStatus,
                               @RequestParam(defaultValue = "1") int returnPage,
                               RedirectAttributes ra) {
        // 删掉之后就查不到名字了，所以要在删除之前先查出来
        Course course = courseService.getById(id);
        if (course == null) {
            ra.addFlashAttribute("msg", "该课程不存在，可能已被删除");
            return backToList(returnStatus, returnPage);
        }

        String error = courseService.deleteCourse(id);
        if (error != null) {
            ra.addFlashAttribute("openCourseId", id);        // 课程还在，保持展开，提示就在眼前
            ra.addFlashAttribute("courseError", error);      // 一次性：刷新就消失
        } else {
            ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已删除");
        }
        return backToList(returnStatus, returnPage);
    }

    // ---------- 课程：发布 ----------

    @PostMapping("/publish")
    public String publishCourse(@RequestParam Long id,
                                @RequestParam(defaultValue = "all") String returnStatus,
                                @RequestParam(defaultValue = "1") int returnPage,
                                RedirectAttributes ra) {
        Course course = courseService.getById(id);
        if (course == null) {
            ra.addFlashAttribute("msg", "该课程不存在，可能已被删除");
            return backToList(returnStatus, returnPage);
        }

        String error = courseService.publishCourse(id);
        ra.addFlashAttribute("openCourseId", id);
        if (error != null) {
            ra.addFlashAttribute("courseError", error);
        } else {
            // 发布之后它会离开"草稿箱"标签，所以提示里说清楚去哪里找
            ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已发布，可以在“已发布”标签里查看");
        }
        return backToList(returnStatus, returnPage);
    }

    // ---------- 课程：取消发布 ----------

    @PostMapping("/unpublish")
    public String unpublishCourse(@RequestParam Long id,
                                  @RequestParam(defaultValue = "all") String returnStatus,
                                  @RequestParam(defaultValue = "1") int returnPage,
                                  RedirectAttributes ra) {
        Course course = courseService.getById(id);
        if (course == null) {
            ra.addFlashAttribute("msg", "该课程不存在，可能已被删除");
            return backToList(returnStatus, returnPage);
        }

        String error = courseService.unpublishCourse(id);
        ra.addFlashAttribute("openCourseId", id);
        if (error != null) {
            ra.addFlashAttribute("courseError", error);
        } else {
            ra.addFlashAttribute("msg", "课程《" + course.getName() + "》已取消发布，回到了草稿箱");
        }
        return backToList(returnStatus, returnPage);
    }

    // ---------- 批次：新增 ----------

    @PostMapping("/batch/save")
    public String saveBatch(SelectBatch batch,
                            @RequestParam(defaultValue = "all") String returnStatus,
                            @RequestParam(defaultValue = "1") int returnPage,
                            RedirectAttributes ra) {
        String error = batchService.addBatch(batch);

        ra.addFlashAttribute("openCourseId", batch.getCourseId());   // 让这门课展开并滚动到它
        if (error == null) {
            ra.addFlashAttribute("msg", "批次已添加");
        } else {
            ra.addFlashAttribute("batchError", error);
            ra.addFlashAttribute("batchForm", batch);                // 一次性：只用于重定向后的第一次显示
        }
        // 回到提交之前所在的标签和页码
        return "redirect:/admin/course/list?status=" + safeStatus(returnStatus)
                + "&pageNum=" + Math.max(returnPage, 1);
    }

    // ---------- 批次：修改 ----------

    @PostMapping("/batch/update")
    public String updateBatch(SelectBatch batch,
                              @RequestParam(defaultValue = "all") String returnStatus,
                              @RequestParam(defaultValue = "1") int returnPage,
                              RedirectAttributes ra) {
        String error = batchService.updateBatch(batch);

        ra.addFlashAttribute("openCourseId", batch.getCourseId());   // Service 里已经改成数据库里的课程 id
        if (error == null) {
            ra.addFlashAttribute("msg", "批次已更新");
        } else {
            ra.addFlashAttribute("editError", error);
            ra.addFlashAttribute("editBatchId", batch.getId());
            ra.addFlashAttribute("editForm", batch);                 // 一次性：只用于重定向后的第一次显示
        }
        return "redirect:/admin/course/list?status=" + safeStatus(returnStatus)
                + "&pageNum=" + Math.max(returnPage, 1);
    }

    // ---------- 批次：删除 ----------

    @PostMapping("/batch/delete")
    public String deleteBatch(@RequestParam Long id,
                              @RequestParam(defaultValue = "all") String returnStatus,
                              @RequestParam(defaultValue = "1") int returnPage,
                              RedirectAttributes ra) {
        // 所属课程以数据库为准；删掉之后就查不到了，所以要在删除之前先查出来
        SelectBatch old = batchService.getById(id);
        if (old == null) {
            ra.addFlashAttribute("msg", "该批次不存在，可能已被删除");
            return backToList(returnStatus, returnPage);
        }

        // 删除之前先记下：这门课是不是已发布（删完最后一个批次，已发布的课程会被自动取消发布）
        Course before = courseService.getById(old.getCourseId());
        boolean wasPublished = before != null && Integer.valueOf(1).equals(before.getStatus());

        String error = batchService.deleteBatch(id);
        ra.addFlashAttribute("openCourseId", old.getCourseId());   // 让这门课保持展开
        if (error == null) {
            Course after = courseService.getById(old.getCourseId());
            if (wasPublished && after != null && Integer.valueOf(0).equals(after.getStatus())) {
                ra.addFlashAttribute("msg", "批次已删除。《" + after.getName()
                        + "》已没有开放批次，已自动取消发布，回到草稿箱");
            } else {
                ra.addFlashAttribute("msg", "批次已删除");
            }
        } else {
            ra.addFlashAttribute("deleteError", error);            // 一次性：刷新就消失
        }
        return backToList(returnStatus, returnPage);
    }

    // ---------- 公共方法 ----------

    private String safeStatus(String status) {
        return List.of("all", "published", "draft").contains(status) ? status : "all";
    }

    /**
     * 回到列表页。课程被删掉或换了标签之后，原来的页码可能已经没有内容了
     * （比如第 2 页只剩一门课，把它删了或发布了），所以先算出现在一共有几页，页码不能超过最后一页。
     */
    private String backToList(String status, int pageNum) {
        String tab = safeStatus(status);
        LambdaQueryWrapper<Course> w = new LambdaQueryWrapper<>();
        if ("published".equals(tab)) {
            w.eq(Course::getStatus, 1);
        } else if ("draft".equals(tab)) {
            w.eq(Course::getStatus, 0);
        }
        long total = courseService.count(w);
        long pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        long safePage = Math.min(Math.max(pageNum, 1), pages);
        return "redirect:/admin/course/list?status=" + tab + "&pageNum=" + safePage;
    }

    /** 列表页需要的数据：课程分页、批次分组、下拉框选项 */
    private void fillList(Model model, int pageNum, String status) {
        String tab = safeStatus(status);
        LambdaQueryWrapper<Course> wrapper = new LambdaQueryWrapper<Course>().orderByAsc(Course::getId);
        if ("published".equals(tab)) {
            wrapper.eq(Course::getStatus, 1);
        } else if ("draft".equals(tab)) {
            wrapper.eq(Course::getStatus, 0);
        }
        Page<Course> page = courseService.page(new Page<>(Math.max(pageNum, 1), PAGE_SIZE), wrapper);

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
        model.addAttribute("grades", batchService.selectableGrades());
        model.addAttribute("rounds", batchService.allowedRounds());
    }
}