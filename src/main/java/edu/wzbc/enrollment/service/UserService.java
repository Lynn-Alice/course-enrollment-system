package edu.wzbc.enrollment.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.wzbc.enrollment.entity.User;

public interface UserService extends IService<User> {

    /**
     * 登录校验：成功返回用户对象，账号不存在或密码错误都返回 null
     */
    User login(String studentNo, String password);
}