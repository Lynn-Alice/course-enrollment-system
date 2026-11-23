package edu.wzbc.enrollment.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Enrollment {
    private Long id;
    private Long userId;
    private Long courseId;
    private Long batchId;
    private LocalDateTime requestTime;
    private LocalDateTime finishTime;
}