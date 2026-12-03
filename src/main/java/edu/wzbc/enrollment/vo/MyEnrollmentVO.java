package edu.wzbc.enrollment.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * "我的选课"页面上的一行：一条选课记录，加上课程和批次的信息。
 */
@Data
public class MyEnrollmentVO {
    private Long enrollmentId;
    private String courseName;
    private String teacher;
    private BigDecimal credit;
    private String roundName;
    private LocalDateTime finishTime;   // 选课成功的时间
}
