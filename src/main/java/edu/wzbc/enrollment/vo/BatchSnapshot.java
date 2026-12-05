package edu.wzbc.enrollment.vo;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 某个批次连同它所属课程的"快照"：这是放进 Redis 缓存的内容，所有同年级的学生共用。
 * 里面不含任何"某个学生自己的"信息（比如这个学生选没选过），那部分每次现查。
 * 缓存要把对象存进 Redis，所以必须实现 Serializable。
 */
@Data
public class BatchSnapshot implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long batchId;
    private Long courseId;
    private String courseName;
    private String teacher;
    private BigDecimal credit;
    private String roundName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer capacity;       // 总名额
    private Integer stock;          // 剩余名额：缓存时的值，最多比数据库"旧" ttl-seconds 秒
}
