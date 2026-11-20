package edu.wzbc.enrollment.entity;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

@Data
public class SelectBatch {
    private Long id;
    private Long courseId;           // 所属课程
    private Integer grade;           // 开放年级
    private String roundName;        // 轮次，如"第一轮""补选"

    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime startTime;

    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime endTime;

    private Integer capacity;        // 本批次总名额
    private Integer stock;           // 本批次剩余名额
}