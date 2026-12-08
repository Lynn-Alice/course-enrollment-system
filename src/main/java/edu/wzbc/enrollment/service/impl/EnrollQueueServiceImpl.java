package edu.wzbc.enrollment.service.impl;

import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.service.PreDeductResult;
import edu.wzbc.enrollment.vo.EnrollTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class EnrollQueueServiceImpl implements EnrollQueueService {

    private static final Logger log = LoggerFactory.getLogger(EnrollQueueServiceImpl.class);

    /**
     * 抢名额并入队，一次原子完成。
     * KEYS：[1] 库存键，[2] 已抢集合，[3] 队列，[4] 这个学生的状态键。
     * ARGV：[1] 学生 id，[2] 批次 id，[3] 状态键的过期秒数。
     * 返回：1 成功入队；0 已满；-1 没有库存键（没预热）；-2 这个学生已经抢到过。
     * 入队的时间戳用 Redis 自己的 TIME，而不是各个应用线程自己的时钟，所以"谁先谁后"是严格的。
     */
    private static final DefaultRedisScript<Long> ENQUEUE_SCRIPT = new DefaultRedisScript<>("""
            local stock = redis.call('GET', KEYS[1])
            if not stock then
                return -1
            end
            if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
                return -2
            end
            if tonumber(stock) <= 0 then
                return 0
            end
            redis.call('DECR', KEYS[1])
            redis.call('SADD', KEYS[2], ARGV[1])
            local t = redis.call('TIME')
            local ms = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
            redis.call('LPUSH', KEYS[3], ARGV[1] .. '|' .. ARGV[2] .. '|' .. string.format('%.0f', ms))
            redis.call('SET', KEYS[4], 'QUEUED', 'EX', ARGV[3])
            return 1
            """, Long.class);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private TrafficQueueProperties props;

    @Override
    public PreDeductResult tryEnqueue(Long batchId, Long userId) {
        if (!props.isEnabled()) {
            return PreDeductResult.SKIPPED;
        }
        try {
            Long r = redis.execute(ENQUEUE_SCRIPT,
                    List.of(RedisKeys.stock(batchId), RedisKeys.enrolledSet(batchId),
                            RedisKeys.QUEUE, RedisKeys.status(userId, batchId)),
                    String.valueOf(userId), String.valueOf(batchId), String.valueOf(props.getStatusTtlSeconds()));
            if (r == null) {
                return PreDeductResult.SKIPPED;
            }
            return switch (r.intValue()) {
                case 1 -> PreDeductResult.SUCCESS;
                case 0 -> PreDeductResult.SOLD_OUT;
                case -2 -> PreDeductResult.DUPLICATE;
                default -> PreDeductResult.SKIPPED;   // -1：没预热，交给同步的数据库流程
            };
        } catch (RuntimeException e) {
            log.warn("入队失败（Redis 不可用？），本次请求改走同步流程：batchId={}, 原因={}", batchId, e.toString());
            return PreDeductResult.SKIPPED;
        }
    }

    @Override
    public List<EnrollTask> poll(int max) {
        List<String> raw;
        try {
            // 从队列尾部取：入队用的是 LPUSH（放头部），所以尾部是最早入队的，先进先出
            raw = redis.opsForList().rightPop(RedisKeys.QUEUE, max);
        } catch (RuntimeException e) {
            log.warn("读取选课队列失败：{}", e.toString());
            return List.of();
        }
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }

        List<EnrollTask> tasks = new ArrayList<>();
        for (String text : raw) {
            try {
                String[] p = text.split("\\|");
                LocalDateTime requestTime = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(Long.parseLong(p[2])), ZoneId.systemDefault());
                tasks.add(new EnrollTask(Long.valueOf(p[0]), Long.valueOf(p[1]), requestTime));
            } catch (RuntimeException e) {
                log.warn("队列里有一条格式不对的任务，已丢弃：{}", text);
            }
        }
        return tasks;
    }

    @Override
    public void markSuccess(Long userId, Long batchId) {
        setStatus(userId, batchId, STATUS_SUCCESS);
    }

    @Override
    public void markFailed(Long userId, Long batchId, String reason) {
        setStatus(userId, batchId, STATUS_FAILED_PREFIX + reason);
    }

    private void setStatus(Long userId, Long batchId, String value) {
        if (!props.isEnabled()) {
            return;
        }
        try {
            redis.opsForValue().set(RedisKeys.status(userId, batchId), value,
                    Duration.ofSeconds(props.getStatusTtlSeconds()));
        } catch (RuntimeException e) {
            log.warn("记录排队状态失败：userId={}, batchId={}, 原因={}", userId, batchId, e.toString());
        }
    }

    @Override
    public String getStatus(Long userId, Long batchId) {
        if (!props.isEnabled()) {
            return null;
        }
        try {
            return redis.opsForValue().get(RedisKeys.status(userId, batchId));
        } catch (RuntimeException e) {
            log.warn("读取排队状态失败：userId={}, batchId={}, 原因={}", userId, batchId, e.toString());
            return null;
        }
    }

    @Override
    public Map<Long, String> getStatuses(Long userId, List<Long> batchIds) {
        Map<Long, String> result = new HashMap<>();
        if (!props.isEnabled() || batchIds == null || batchIds.isEmpty()) {
            return result;
        }
        try {
            List<String> keys = batchIds.stream().map(id -> RedisKeys.status(userId, id)).toList();
            List<String> values = redis.opsForValue().multiGet(keys);   // 一次取回，顺序和 keys 一致，没有的是 null
            if (values != null) {
                for (int i = 0; i < batchIds.size(); i++) {
                    if (values.get(i) != null) {
                        result.put(batchIds.get(i), values.get(i));
                    }
                }
            }
        } catch (RuntimeException e) {
            log.warn("批量读取排队状态失败：userId={}, 原因={}", userId, e.toString());
            result.clear();
        }
        return result;
    }

    @Override
    public long size() {
        try {
            Long n = redis.opsForList().size(RedisKeys.QUEUE);
            return n == null ? 0 : n;
        } catch (RuntimeException e) {
            log.warn("读取队列长度失败：{}", e.toString());
            return 0;
        }
    }

    @Override
    public void clearAll() {
        if (!props.isEnabled()) {
            return;
        }
        try {
            redis.delete(RedisKeys.QUEUE);
            Set<String> keys = redis.keys(RedisKeys.STATUS_PREFIX + "*");   // 只在启动时执行一次，键很少，用 KEYS 没问题
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (RuntimeException e) {
            log.warn("清空选课队列失败：{}", e.toString());
        }
    }
}
