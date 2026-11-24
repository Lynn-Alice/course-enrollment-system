package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.mapper.UserMapper;
import edu.wzbc.enrollment.service.UserService;
import org.springframework.stereotype.Service;

@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {
}