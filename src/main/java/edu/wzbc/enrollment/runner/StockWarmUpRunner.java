package edu.wzbc.enrollment.runner;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.Enrollment;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.EnrollmentMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.EnrollQueueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 项目启动后，把所有已发布课程的批次预热进 Redis（库存键 batch:stock:{批次id}、已抢集合 enroll:set:{批次id}）。
 * 为什么需要它：发布课程时才会预热，而在排队层做出来之前就已经发布的课程、或者 Redis 被清空过之后，
 * Redis 里是没有这些键的。
 * 这里一律以数据库为准、覆盖 Redis 里已有的键：库存取数据库里的 stock，已抢集合取数据库里已选上这个批次的学生。
 * 所以每次启动都会把 Redis 和数据库重新对齐（上次崩溃、归还失败留下的偏差也会被校正）。
 * 排队模式（async）下，启动时还会先清空选课队列和排队状态：重启前没处理完的请求直接丢弃，
 * 因为下面会按数据库重新预热名额，这些学生需要重新点一次选课。
 * 排队层的总开关关闭时，什么也不做。
 */
@Component
public class StockWarmUpRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StockWarmUpRunner.class);

    @Autowired
    private TrafficQueueProperties props;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private SelectBatchMapper batchMapper;

    @Autowired
    private EnrollmentMapper enrollmentMapper;

    @Autowired
    private BatchStockService batchStockService;

    @Autowired
    private EnrollQueueService queueService;

    @Override
    public void run(ApplicationArguments args) {
        if (!props.isEnabled()) {
            return;
        }
        if (props.isAsync()) {
            queueService.clearAll();
        }
        try {
            // 已发布的课程
            List<Long> courseIds = courseMapper
                    .selectList(new LambdaQueryWrapper<Course>().eq(Course::getStatus, 1))
                    .stream().map(Course::getId).toList();
            if (courseIds.isEmpty()) {
                log.info("预热名额：没有已发布的课程，无需预热");
                return;
            }

            // 这些课程的所有批次
            List<SelectBatch> batches = batchMapper.selectList(
                    new LambdaQueryWrapper<SelectBatch>().in(SelectBatch::getCourseId, courseIds));
            if (batches.isEmpty()) {
                return;
            }

            // 每个批次已经有哪些学生选上了：批次 id -> 学生 id 列表
            List<Long> batchIds = batches.stream().map(SelectBatch::getId).toList();
            Map<Long, List<Long>> usersByBatch = enrollmentMapper
                    .selectList(new LambdaQueryWrapper<Enrollment>().in(Enrollment::getBatchId, batchIds))
                    .stream().collect(Collectors.groupingBy(Enrollment::getBatchId,
                            Collectors.mapping(Enrollment::getUserId, Collectors.toList())));

            for (SelectBatch b : batches) {
                batchStockService.warmUp(b.getId(), b.getStock(),
                        usersByBatch.getOrDefault(b.getId(), List.of()));
            }
            log.info("预热名额完成：{} 个批次", batches.size());
        } catch (RuntimeException e) {
            // 预热失败不影响启动：Redis 里没有键时，选课会自动改走数据库
            log.warn("预热名额失败，选课将直接走数据库：{}", e.toString());
        }
    }
}
