package edu.wzbc.enrollment;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@MapperScan("edu.wzbc.enrollment.mapper")
@SpringBootApplication
public class CourseEnrollmentSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(CourseEnrollmentSystemApplication.class, args);
    }

}
