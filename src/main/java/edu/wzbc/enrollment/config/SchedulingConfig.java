package edu.wzbc.enrollment.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 打开 Spring 的定时任务功能，@Scheduled 才会生效（队列消费者要用）。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
