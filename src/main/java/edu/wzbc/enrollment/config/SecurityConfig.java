package edu.wzbc.enrollment.config;

import edu.wzbc.enrollment.filter.RateLimitFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity   // 开启方法授权：@PreAuthorize
public class SecurityConfig {

    /** 密码编码器：BCrypt 自带随机盐，数据库里存的是 60 位的哈希 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 限流过滤器只放进 Spring Security 的过滤器链里。
     * Spring Boot 会自动把容器里所有的过滤器再注册一遍，这里把那一次自动注册关掉，免得重复。
     */
    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter filter) {
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   RateLimitFilter rateLimitFilter) throws Exception {
        http
                // ---------- Web 授权：谁能访问哪些路径 ----------
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/error", "/favicon.ico",
                                "/css/**", "/js/**", "/images/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/student/**").hasRole("STUDENT")
                        .anyRequest().authenticated())

                // ---------- 表单登录 ----------
                .formLogin(form -> form
                        .loginPage("/login")                // 自定义登录页
                        .loginProcessingUrl("/login")       // 表单提交到这里，由框架处理
                        .usernameParameter("studentNo")     // 表单里账号输入框的 name
                        .passwordParameter("password")
                        .defaultSuccessUrl("/", true)       // 登录成功一律去 /，再按角色分流
                        .failureUrl("/login?error")
                        .permitAll())

                // ---------- 退出登录：默认要 POST，并带 CSRF 令牌 ----------
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll())

                // ---------- 没登录时的处理：跳登录页；会话失效（超时）的带上 ?expired ----------
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            // 浏览器带着会话编号来，但服务器已经找不到它：说明会话失效了
                            boolean expired = request.getRequestedSessionId() != null
                                    && !request.isRequestedSessionIdValid();
                            response.sendRedirect(request.getContextPath()
                                    + (expired ? "/login?expired" : "/login"));
                        }))

                // ---------- 限流：放在授权检查之后，走到这里的一定是有权限的已登录用户 ----------
                .addFilterAfter(rateLimitFilter, AuthorizationFilter.class);

        // CSRF 防护默认开启：所有 POST 表单只要用 th:action，Thymeleaf 会自动带上令牌
        return http.build();
    }
}
