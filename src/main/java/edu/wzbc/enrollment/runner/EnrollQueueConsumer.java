package edu.wzbc.enrollment.runner;

import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.service.EnrollmentService;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.EnrollTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 选课队列的消费者：每隔一小段时间，从队列里取出最多 consume-batch-size 个任务，一个一个落库。
 * 这就是"削峰"的阀门：不管有多少人同时抢到了名额，写数据库的速度都不会超过这里设定的上限。
 * <p>
 * 只有 traffic.queue.enabled 和 traffic.queue.async 都是 true 时才会创建这个 Bean。
 * Spring 的定时任务默认只有一个线程，所以任务是按先后顺序一个一个处理的：队列里谁先进，谁先落库。
 */
@Component
@ConditionalOnProperty(prefix = "traffic.queue", name = {"enabled", "async"}, havingValue = "true")
public class EnrollQueueConsumer {

    private static final Logger log = LoggerFactory.getLogger(EnrollQueueConsumer.class);

    @Autowired
    private TrafficQueueProperties props;

    @Autowired
    private EnrollQueueService queueService;

    @Autowired
    private EnrollmentService enrollmentService;

    @Autowired
    private BatchStockService batchStockService;

    @Autowired
    private TrafficMonitorService monitor;

    // 第一次执行也要等一个间隔：启动时队列是空的，没必要立刻跑
    @Scheduled(initialDelayString = "${traffic.queue.consume-interval-ms:100}",
            fixedDelayString = "${traffic.queue.consume-interval-ms:100}")
    public void consume() {
        List<EnrollTask> tasks = queueService.poll(props.getConsumeBatchSize());
        for (EnrollTask task : tasks) {
            handle(task);
        }
    }

    private void handle(EnrollTask task) {
        String error;
        try {
            // 通过 Service 的代理调用，@Transactional 才会生效：扣名额和写选课记录在同一个事务里
            error = enrollmentService.persist(task.getUserId(), task.getBatchId(), task.getRequestTime());
        } catch (RuntimeException e) {
            log.warn("处理选课任务时出错：{}，原因={}", task, e.toString());
            error = "系统繁忙，选课没有成功，请稍后再试";
        }

        if (error == null) {
            queueService.markSuccess(task.getUserId(), task.getBatchId());
            monitor.record(TrafficResult.PERSISTED_OK, task.getUserId(), task.getBatchId());
        } else {
            // 落库没成功：把 Redis 里预扣的名额还回去，再记下失败原因
            batchStockService.release(task.getBatchId(), task.getUserId());
            queueService.markFailed(task.getUserId(), task.getBatchId(), error);
            monitor.record(TrafficResult.PERSISTED_FAILED, task.getUserId(), task.getBatchId());
        }
    }
}
