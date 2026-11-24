package edu.wzbc.enrollment.security;

import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 自定义 UserDetailsService（课件 7.3.2 的第三种认证方式）：按学号查用户 */
@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    @Autowired
    private UserService userService;

    @Override
    public UserDetails loadUserByUsername(String studentNo) throws UsernameNotFoundException {
        User user = userService.lambdaQuery().eq(User::getStudentNo, studentNo).one();
        if (user == null) {
            // 框架默认会把"账号不存在"和"密码错误"合并成同一个失败结果，不泄露账号是否存在
            throw new UsernameNotFoundException("账号不存在");
        }
        return new LoginUser(user);
    }
}