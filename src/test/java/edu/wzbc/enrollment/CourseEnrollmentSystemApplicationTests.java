package edu.wzbc.enrollment;

import edu.wzbc.enrollment.mapper.*;
import edu.wzbc.enrollment.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CourseEnrollmentSystemApplicationTests {

    @Autowired private UserMapper userMapper;
    @Autowired private SelectBatchMapper batchMapper;
    @Autowired private CourseMapper courseMapper;
    @Autowired private EnrollmentMapper enrollmentMapper;
    @Autowired private TrafficLogMapper trafficLogMapper;
    @Autowired private UserService userService;

    @Test
    void contextLoads() {
    }

    @Test
    void testDatabaseConnection() {
        System.out.println("sys_user 行数: " + userMapper.selectCount(null));
        System.out.println("select_batch 行数: " + batchMapper.selectCount(null));
        System.out.println("course 行数: " + courseMapper.selectCount(null));
        System.out.println("enrollment 行数: " + enrollmentMapper.selectCount(null));
        System.out.println("traffic_log 行数: " + trafficLogMapper.selectCount(null));
    }

    @Test
    void testNewModel() {
        System.out.println("课程 1: " + courseMapper.selectById(1L));
        System.out.println("批次 1: " + batchMapper.selectById(1L));
    }

//    @Test
//    void testLogin() {
//        System.out.println("正确密码: " + userService.login("2024001", "123456"));
//        System.out.println("错误密码: " + userService.login("2024001", "000000"));
//    }
}