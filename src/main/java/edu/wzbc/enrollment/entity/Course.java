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
    private Integer capacity;
    private Integer stock;
    private Long batchId;
    private LocalDateTime createTime;
}