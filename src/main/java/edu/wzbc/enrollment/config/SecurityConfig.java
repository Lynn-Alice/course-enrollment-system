package edu.wzbc.enrollment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity   // 开启方法授权：@PreAuthorize
public class SecurityConfig {

    /** 密码编码器：BCrypt 自带随机盐，数据库里存的是 60 位的哈希 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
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
                        }));

        // CSRF 防护默认开启：所有 POST 表单只要用 th:action，Thymeleaf 会自动带上令牌
        return http.build();
    }
}