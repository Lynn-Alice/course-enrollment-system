package edu.wzbc.enrollment.security;

import edu.wzbc.enrollment.entity.User;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * 登录用户：Spring Security 认为的"当前用户"。
 * 只存页面和业务需要的字段，不直接存整个 User 实体。
 */
public class LoginUser implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String studentNo;
    private final String name;
    private final Integer role;     // 数据库里的 role：1 管理员，0 学生
    private final Integer grade;
    private String password;

    public LoginUser(User user) {
        this.id = user.getId();
        this.studentNo = user.getStudentNo();
        this.name = user.getName();
        this.role = user.getRole();
        this.grade = user.getGrade();
        this.password = user.getPassword();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public Integer getRole() { return role; }
    public Integer getGrade() { return grade; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        // Spring Security 的角色要带 ROLE_ 前缀（课件第 37 页）
        String authority = (role != null && role == 1) ? "ROLE_ADMIN" : "ROLE_STUDENT";
        return List.of(new SimpleGrantedAuthority(authority));
    }

    @Override
    public String getPassword() { return password; }

    @Override
    public String getUsername() { return studentNo; }

    /** 认证成功后，框架会调用它把密码清掉（课件第 32 页：密码通常会被移除） */
    @Override
    public void eraseCredentials() { this.password = null; }

    // 账号过期、锁定、停用这些功能，本项目暂时不涉及，全部返回 true
    @Override
    public boolean isAccountNonExpired() { return true; }

    @Override
    public boolean isAccountNonLocked() { return true; }

    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() { return true; }
}