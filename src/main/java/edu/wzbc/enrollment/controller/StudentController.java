package edu.wzbc.enrollment.controller;

import edu.wzbc.enrollment.security.LoginUser;
import edu.wzbc.enrollment.service.EnrollmentService;
import edu.wzbc.enrollment.service.EnrollmentSubmitService;
import edu.wzbc.enrollment.vo.EnrollResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 学生端。学生是谁、几年级，都从登录信息里取，不信任页面传来的任何身份字段。
 * 所有 POST 处理完一律重定向，提示用一次性的闪存属性带回去。
 */
@Controller
@RequestMapping("/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentController {

    @Autowired
    private EnrollmentService enrollmentService;

    @Autowired
    private EnrollmentSubmitService enrollmentSubmitService;

    @GetMapping("/index")
    public String index() {
        return "student/index";
    }

    // ---------- 可选课程 ----------

    @GetMapping("/courses")
    public String courses(@AuthenticationPrincipal LoginUser user, Model model) {
        model.addAttribute("batches", enrollmentService.listAvailable(user.getId(), user.getGrade()));
        return "student/courses";
    }

    // ---------- 选课 ----------

    @PostMapping("/enroll")
    public String enroll(@AuthenticationPrincipal LoginUser user,
                         @RequestParam Long batchId,
                         RedirectAttributes ra) {
        EnrollResult result = enrollmentSubmitService.submit(user.getId(), user.getGrade(), batchId);
        switch (result.getStatus()) {
            case DONE -> ra.addFlashAttribute("msg", "选课成功");
            case QUEUED -> ra.addFlashAttribute("msg", "选课请求已受理，正在排队处理中，稍后到「我的选课」查看结果");
            default -> ra.addFlashAttribute("error", result.getMessage());   // 一次性：刷新就消失
        }
        return "redirect:/student/courses";
    }

    // ---------- 我的选课 ----------

    @GetMapping("/my")
    public String my(@AuthenticationPrincipal LoginUser user, Model model) {
        model.addAttribute("list", enrollmentService.listMine(user.getId()));
        return "student/my";
    }
}
