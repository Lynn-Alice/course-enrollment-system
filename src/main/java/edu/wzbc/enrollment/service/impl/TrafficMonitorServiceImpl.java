package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.wzbc.enrollment.config.TrafficFileLogConfig;
import edu.wzbc.enrollment.config.TrafficMonitorProperties;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.service.TrafficResult;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 流量监控的实现。Redis 里的键：
 *   traffic:count:{结果类型}   各结果的累计次数（字符串计数）；个人限流、全局限流沿用原有的键 traffic:limited:user / traffic:limited:global
 *   traffic:sec:{epoch 秒}     这一秒内各结果的次数（哈希，字段是结果类型），120 秒后自动过期，监控页只读最近 60 秒
 * 统计和每秒计数放在同一段 Lua 脚本里，一次往返完成，尽量少拖慢选课请求。
 */
@Service
public class TrafficMonitorServiceImpl implements TrafficMonitorService {

    private static final Logger log = LoggerFactory.getLogger(TrafficMonitorServiceImpl.class);

    /** 文件日志专用的 logger，只在文件日志开关打开时才有输出（见 TrafficFileLogConfig） */
    private static final Logger fileLog = LoggerFactory.getLogger(TrafficFileLogConfig.LOGGER_NAME);

    private static final String COUNT_PREFIX = "traffic:count:";
    private static final String SECOND_PREFIX = "traffic:sec:";
    private static final String LIMITED_USER_KEY = "traffic:limited:user";
    private static final String LIMITED_GLOBAL_KEY = "traffic:limited:global";

    /** 监控页展示最近多少秒 */
    private static final int WINDOW_SECONDS = 60;
    /** 每秒计数的键保留多少秒（比窗口长一些，避免边界上刚好过期） */
    private static final int SECOND_KEY_TTL_SECONDS = 120;

    /**
     * KEYS：[1] 累计数键，[2] 这一秒的哈希键。ARGV：[1] 哈希字段（结果类型，空字符串表示不进每秒统计），[2] 过期秒数。
     * 累计数加 1；需要的话，这一秒的哈希里对应字段加 1，并刷新过期时间。
     */
    private static final DefaultRedisScript<Long> RECORD_SCRIPT = new DefaultRedisScript<>("""
            redis.call('INCR', KEYS[1])
            if ARGV[1] ~= '' then
                redis.call('HINCRBY', KEYS[2], ARGV[1], 1)
                redis.call('EXPIRE', KEYS[2], tonumber(ARGV[2]))
            end
            return 1
            """, Long.class);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private TrafficMonitorProperties props;

    @Autowired
    private SelectBatchMapper batchMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private BatchStockService batchStockService;

    @Autowired
    private EnrollQueueService queueService;

    @Override
    public void record(TrafficResult result, Long userId, Long batchId) {
        try {
            if (props.isEnabled()) {
                long second = System.currentTimeMillis() / 1000;
                redis.execute(RECORD_SCRIPT,
                        List.of(totalKey(result), SECOND_PREFIX + second),
                        result.isRequest() ? result.name() : "",
                        String.valueOf(SECOND_KEY_TTL_SECONDS));
            } else if (result.isLimited()) {
                // 监控关闭时，限流次数照旧累计（沿用原有行为，压测验证记录里也用到了这两个键）
                redis.opsForValue().increment(totalKey(result));
            }
        } catch (RuntimeException e) {
            log.warn("记录流量统计失败（Redis 不可用？）：result={}, 原因={}", result, e.toString());
        }

        if (props.isFileLogEnabled()) {
            try {
                fileLog.info("userId={} batchId={} result={}",
                        userId == null ? "-" : userId, batchId == null ? "-" : batchId, result.name());
            } catch (RuntimeException e) {
                log.warn("写流量文件日志失败：{}", e.toString());
            }
        }
    }

    @Override
    public TrafficStatsVO snapshot() {
        long now = System.currentTimeMillis();
        return new TrafficStatsVO(
                props.isEnabled(),
                props.isFileLogEnabled(),
                now,
                queueService.size(),
                readTotals(),
                readSeconds(now / 1000),
                readBatches());
    }

    @Override
    public boolean reset() {
        try {
            List<String> keys = new ArrayList<>(
                    Arrays.stream(TrafficResult.values()).map(this::totalKey).toList());
            Set<String> secondKeys = redis.keys(SECOND_PREFIX + "*");   // 只在管理员点"清零"时执行，键很少
            if (secondKeys != null) {
                keys.addAll(secondKeys);
            }
            redis.delete(keys);
            return true;
        } catch (RuntimeException e) {
            log.warn("清零流量统计失败：{}", e.toString());
            return false;
        }
    }

    // ---------- 读取 ----------

    private List<TrafficStatsVO.Total> readTotals() {
        TrafficResult[] all = TrafficResult.values();
        List<String> values = null;
        try {
            values = redis.opsForValue().multiGet(Arrays.stream(all).map(this::totalKey).toList());
        } catch (RuntimeException e) {
            log.warn("读取流量累计数失败：{}", e.toString());
        }
        List<TrafficStatsVO.Total> totals = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            String v = (values == null) ? null : values.get(i);
            totals.add(new TrafficStatsVO.Total(all[i].name(), all[i].getLabel(), all[i].isRequest(), parse(v)));
        }
        return totals;
    }

    /** 最近 60 秒，从旧到新，没有记录的秒也占一个位置（次数为 0） */
    private List<TrafficStatsVO.Second> readSeconds(long nowSecond) {
        long from = nowSecond - WINDOW_SECONDS + 1;
        List<Object> rows = List.of();
        try {
            // 管道一次发出 60 个读取，只需一次往返
            rows = redis.executePipelined((RedisCallback<Object>) connection -> {
                for (long s = from; s <= nowSecond; s++) {
                    connection.hashCommands().hGetAll((SECOND_PREFIX + s).getBytes(StandardCharsets.UTF_8));
                }
                return null;
            });
        } catch (RuntimeException e) {
            log.warn("读取每秒统计失败：{}", e.toString());
        }

        List<TrafficStatsVO.Second> seconds = new ArrayList<>();
        for (int i = 0; i < WINDOW_SECONDS; i++) {
            Map<String, Long> counts = new LinkedHashMap<>();
            long total = 0;
            Object row = (i < rows.size()) ? rows.get(i) : null;
            if (row instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    long n = parse(String.valueOf(e.getValue()));
                    counts.put(String.valueOf(e.getKey()), n);
                    total += n;
                }
            }
            seconds.add(new TrafficStatsVO.Second(from + i, total, counts));
        }
        return seconds;
    }

    /** 已发布课程的各批次：数据库库存，加上 Redis 里的库存（排队层关闭或没预热时为 null） */
    private List<TrafficStatsVO.BatchRow> readBatches() {
        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>().eq(Course::getStatus, 1));
        if (courses.isEmpty()) {
            return List.of();
        }
        Map<Long, Course> courseById = courses.stream()
                .collect(Collectors.toMap(Course::getId, Function.identity()));
        List<SelectBatch> batches = batchMapper.selectList(new LambdaQueryWrapper<SelectBatch>()
                .in(SelectBatch::getCourseId, courseById.keySet())
                .orderByAsc(SelectBatch::getId));
        if (batches.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> redisStock = batchStockService.getStocks(batches.stream().map(SelectBatch::getId).toList());

        List<TrafficStatsVO.BatchRow> rows = new ArrayList<>();
        for (SelectBatch b : batches) {
            Course c = courseById.get(b.getCourseId());
            String title = "《" + (c == null ? "（课程已不存在）" : c.getName()) + "》（" + b.getRoundName() + "）";
            rows.add(new TrafficStatsVO.BatchRow(b.getId(), title, b.getGrade(), b.getCapacity(),
                    b.getStock(), redisStock.get(b.getId())));
        }
        return rows;
    }

    // ---------- 小工具 ----------

    private String totalKey(TrafficResult result) {
        return switch (result) {
            case LIMITED_USER -> LIMITED_USER_KEY;
            case LIMITED_GLOBAL -> LIMITED_GLOBAL_KEY;
            default -> COUNT_PREFIX + result.name();
        };
    }

    private long parse(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
