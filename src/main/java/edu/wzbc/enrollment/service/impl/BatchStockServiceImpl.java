package edu.wzbc.enrollment.service.impl;

import edu.wzbc.enrollment.config.TrafficQueueProperties;
import edu.wzbc.enrollment.service.BatchStockService;
import edu.wzbc.enrollment.service.PreDeductResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class BatchStockServiceImpl implements BatchStockService {

    private static final Logger log = LoggerFactory.getLogger(BatchStockServiceImpl.class);

    /**
     * 抢名额。KEYS[1] 是库存键，KEYS[2] 是已抢集合，ARGV[1] 是学生 id。
     * Redis 执行 Lua 脚本时不会被别的命令打断，所以"检查再减 1"是原子的，不会超卖。
     * 返回：1 抢到；0 已满；-1 没有库存键（没预热）；-2 这个学生已经抢到过。
     */
    private static final DefaultRedisScript<Long> DEDUCT_SCRIPT = new DefaultRedisScript<>("""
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
            return 1
            """, Long.class);

    /**
     * 还名额：只有这个学生确实在已抢集合里，才把他移除并把库存加 1。
     * 这样同一个学生被还两次，库存也只会加一次。
     */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SREM', KEYS[2], ARGV[1]) == 1 and redis.call('EXISTS', KEYS[1]) == 1 then
                redis.call('INCR', KEYS[1])
            end
            return 1
            """, Long.class);

    /** 预热。ARGV[1] 是库存，ARGV[2] 开始是已选上的学生 id。库存键最后才写，写好之前别人看到的都是"没预热" */
    private static final DefaultRedisScript<Long> WARM_UP_SCRIPT = new DefaultRedisScript<>("""
            redis.call('DEL', KEYS[2])
            for i = 2, #ARGV do
                redis.call('SADD', KEYS[2], ARGV[i])
            end
            redis.call('SET', KEYS[1], ARGV[1])
            return 1
            """, Long.class);

    /** 按差值调整库存；库存键不存在时什么也不做，免得凭空造出一个键 */
    private static final DefaultRedisScript<Long> ADJUST_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 1 then
                redis.call('INCRBY', KEYS[1], ARGV[1])
            end
            return 1
            """, Long.class);

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private TrafficQueueProperties props;

    private static String stockKey(Long batchId) {
        return RedisKeys.stock(batchId);
    }

    private static String setKey(Long batchId) {
        return RedisKeys.enrolledSet(batchId);
    }

    @Override
    public PreDeductResult tryDeduct(Long batchId, Long userId) {
        if (!props.isEnabled()) {
            return PreDeductResult.SKIPPED;
        }
        try {
            Long r = redis.execute(DEDUCT_SCRIPT,
                    List.of(stockKey(batchId), setKey(batchId)), String.valueOf(userId));
            if (r == null) {
                return PreDeductResult.SKIPPED;
            }
            return switch (r.intValue()) {
                case 1 -> PreDeductResult.SUCCESS;
                case 0 -> PreDeductResult.SOLD_OUT;
                case -2 -> PreDeductResult.DUPLICATE;
                default -> PreDeductResult.SKIPPED;   // -1：没预热，交给数据库
            };
        } catch (RuntimeException e) {
            // Redis 出了问题时放行：预减是加速手段，不能因为它坏了让所有人都选不了课
            log.warn("预减库存失败（Redis 不可用？），本次请求改走数据库：batchId={}, 原因={}", batchId, e.toString());
            return PreDeductResult.SKIPPED;
        }
    }

    @Override
    public void release(Long batchId, Long userId) {
        if (!props.isEnabled()) {
            return;
        }
        try {
            redis.execute(RELEASE_SCRIPT,
                    List.of(stockKey(batchId), setKey(batchId)), String.valueOf(userId));
        } catch (RuntimeException e) {
            // 还不回去，Redis 里的库存会比真实的少 1（少卖）。下次启动预热时会按数据库重新校正
            log.warn("归还预扣的名额失败：batchId={}, userId={}, 原因={}", batchId, userId, e.toString());
        }
    }

    @Override
    public void warmUp(Long batchId, int stock, Collection<Long> userIds) {
        if (!props.isEnabled()) {
            return;
        }
        try {
            Object[] args = new Object[1 + userIds.size()];
            args[0] = String.valueOf(stock);
            int i = 1;
            for (Long userId : userIds) {
                args[i++] = String.valueOf(userId);
            }
            redis.execute(WARM_UP_SCRIPT, List.of(stockKey(batchId), setKey(batchId)), args);
        } catch (RuntimeException e) {
            log.warn("预热名额失败：batchId={}, 原因={}", batchId, e.toString());
        }
    }

    @Override
    public void warmUp(Long batchId, int stock) {
        warmUp(batchId, stock, List.of());
    }

    @Override
    public void adjust(Long batchId, int delta) {
        if (!props.isEnabled() || delta == 0) {
            return;
        }
        try {
            redis.execute(ADJUST_SCRIPT, List.of(stockKey(batchId)), String.valueOf(delta));
        } catch (RuntimeException e) {
            log.warn("调整名额失败：batchId={}, delta={}, 原因={}", batchId, delta, e.toString());
        }
    }

    @Override
    public void remove(Long batchId) {
        if (!props.isEnabled()) {
            return;
        }
        try {
            redis.delete(List.of(stockKey(batchId), setKey(batchId)));
        } catch (RuntimeException e) {
            log.warn("清除名额键失败：batchId={}, 原因={}", batchId, e.toString());
        }
    }

    @Override
    public Map<Long, Integer> getStocks(List<Long> batchIds) {
        Map<Long, Integer> result = new HashMap<>();
        if (!props.isEnabled() || batchIds == null || batchIds.isEmpty()) {
            return result;
        }
        try {
            List<String> keys = batchIds.stream().map(RedisKeys::stock).toList();
            List<String> values = redis.opsForValue().multiGet(keys);   // 一次取回，顺序和 keys 一致，没有的是 null
            if (values != null) {
                for (int i = 0; i < batchIds.size(); i++) {
                    if (values.get(i) != null) {
                        result.put(batchIds.get(i), Integer.valueOf(values.get(i)));
                    }
                }
            }
        } catch (RuntimeException e) {
            // 包括 Redis 不可用，也包括值不是数字：都当作没有，调用方改用数据库里的值
            log.warn("批量读取名额失败，页面改用数据库里的余量：{}", e.toString());
            result.clear();
        }
        return result;
    }
}
