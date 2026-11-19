package edu.wzbc.enrollment.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class TrafficLog {
    private Long id;
    private Long userId;
    private Long courseId;
    private String result;
    private LocalDateTime requestTime;
}