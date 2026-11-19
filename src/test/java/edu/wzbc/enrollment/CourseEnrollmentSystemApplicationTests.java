package edu.wzbc.enrollment;

import edu.wzbc.enrollment.mapper.*;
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
}