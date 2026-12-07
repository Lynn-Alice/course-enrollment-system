package edu.wzbc.enrollment.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 队列里的一个选课任务：谁、选哪个批次、什么时候抢到的名额。
 * 在 Redis 队列里存成 "学生id|批次id|毫秒时间戳" 这样一段文本。
 */
@Data
@AllArgsConstructor
public class EnrollTask {
    private Long userId;
    private Long batchId;
    private LocalDateTime requestTime;   // 抢到名额的时间（用 Redis 的时钟），会写进 enrollment.request_time
}
