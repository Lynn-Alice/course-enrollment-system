package edu.wzbc.enrollment.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * "可选课程"页面上的一行：一个批次，加上它所属课程的信息，以及这个学生现在能不能选。
 */
@Data
public class AvailableBatchVO {
    private Long batchId;
    private Long courseId;
    private String courseName;
    private String teacher;
    private BigDecimal credit;
    private String roundName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer stock;          // 剩余名额
    private Integer capacity;       // 总名额
    private String statusText;      // 已选 / 本课程已选 / 未开始 / 进行中 / 已满 / 已结束
    private boolean canEnroll;      // 只有"进行中、没满、这门课没选过"才为 true
    private boolean queued;         // 排队模式下，这个学生正在这个批次上排队：页面显示"查看排队进度"的链接
}
