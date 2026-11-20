package edu.wzbc.enrollment.filter;

import edu.wzbc.enrollment.entity.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class LoginCheckFilter extends OncePerRequestFilter {

    private static final String[] WHITE_EXACT = {"/login", "/logout", "/error", "/favicon.ico"};
    private static final String[] WHITE_PREFIX = {"/css/", "/js/", "/images/"};

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String uri = request.getRequestURI();

        // 1. 白名单：直接放行
        if (isWhite(uri)) {
            chain.doFilter(request, response);
            return;
        }

        // 2. 认证：没登录就送回登录页
        HttpSession session = request.getSession(false);
        User user = (session == null) ? null : (User) session.getAttribute("loginUser");
        if (user == null) {
            // 浏览器带着会话编号来，但服务器已经找不到它：说明这个会话失效了（超时）
            boolean expired = request.getRequestedSessionId() != null
                    && !request.isRequestedSessionIdValid();
            response.sendRedirect(expired ? "/login?expired" : "/login");
            return;
        }

        // 3. 授权：管理端只给管理员，学生端只给学生
        if (uri.startsWith("/admin/") && user.getRole() != 1) {
            forbidden(response, "该页面仅限管理员。", "/student/index");
            return;
        }
        if (uri.startsWith("/student/") && user.getRole() != 0) {
            forbidden(response, "该页面仅限学生。", "/admin/index");
            return;
        }

        // 4. 都通过了，放行
        chain.doFilter(request, response);
    }

    private void forbidden(HttpServletResponse response, String msg, String backUrl) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().write(
                "<h3>403 无权访问</h3><p>" + msg + "</p><a href='" + backUrl + "'>返回首页</a>");
    }

    private boolean isWhite(String uri) {
        for (String s : WHITE_EXACT) {
            if (s.equals(uri)) {
                return true;
            }
        }
        for (String p : WHITE_PREFIX) {
            if (uri.startsWith(p)) {
                return true;
            }
        }
        return false;
    }
}