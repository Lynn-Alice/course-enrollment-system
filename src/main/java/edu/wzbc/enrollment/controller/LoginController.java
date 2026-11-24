package edu.wzbc.enrollment.controller;

import edu.wzbc.enrollment.security.LoginUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {

    @GetMapping("/login")
    public String loginPage() {
        // 已经登录的人再打开登录页，直接送回他自己的首页
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser) {
            return "redirect:/";
        }
        return "login";
    }

    /** 登录成功后统一来到这里，再按角色分流：管理员去管理端，学生去学生端 */
    @GetMapping("/")
    public String home(Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return admin ? "redirect:/admin/index" : "redirect:/student/index";
    }
}