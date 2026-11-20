package edu.wzbc.enrollment.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class Course {
    private Long id;
    private String name;
    private String teacher;
    private BigDecimal credit;
    private Integer status;          // 0 草稿，1 已发布
    private LocalDateTime createTime;
}