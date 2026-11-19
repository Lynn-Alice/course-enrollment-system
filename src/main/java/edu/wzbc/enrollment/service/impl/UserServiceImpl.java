package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.mapper.UserMapper;
import edu.wzbc.enrollment.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;

@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    @Override
    public User login(String studentNo, String password) {
        // 1. 按学号查用户
        User user = this.lambdaQuery().eq(User::getStudentNo, studentNo).one();
        if (user == null) {
            return null;
        }
        // 2. 把输入的密码算成 MD5，再和数据库里存的比较
        String md5 = DigestUtils.md5DigestAsHex(password.getBytes(StandardCharsets.UTF_8));
        return md5.equals(user.getPassword()) ? user : null;
    }
}