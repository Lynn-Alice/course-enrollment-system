package edu.wzbc.enrollment.controller;

import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class LoginController {

    @Autowired
    private UserService userService;

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String studentNo,
                        @RequestParam String password,
                        HttpSession session,
                        Model model) {
        User user = userService.login(studentNo, password);
        if (user == null) {
            model.addAttribute("error", "账号或密码错误");
            return "login";
        }
        user.setPassword(null);                  // 不把密码放进 Session
        session.setAttribute("loginUser", user); // 记住这个人
        return "redirect:/index";
    }

    @GetMapping("/index")
    public String index() {
        return "index";
    }
}