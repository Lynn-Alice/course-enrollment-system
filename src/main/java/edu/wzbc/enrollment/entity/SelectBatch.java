package edu.wzbc.enrollment.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class SelectBatch {
    private Long id;
    private String name;
    private Integer grade;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
}