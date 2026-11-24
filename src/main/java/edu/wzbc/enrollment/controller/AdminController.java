package edu.wzbc.enrollment.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")   // 方法授权：和 SecurityConfig 里的 Web 授权是两层防护
public class AdminController {

    @GetMapping("/index")
    public String index() {
        return "admin/index";
    }
}