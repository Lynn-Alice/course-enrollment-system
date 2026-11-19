package edu.wzbc.enrollment.filter;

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

    // 完全相等就放行的地址
    private static final String[] WHITE_EXACT = {"/login", "/logout", "/error", "/favicon.ico"};
    // 以这些开头就放行的地址（静态资源）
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

        // 2. 已登录：放行
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("loginUser") != null) {
            chain.doFilter(request, response);
            return;
        }

        // 3. 未登录：送回登录页
        response.sendRedirect("/login");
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