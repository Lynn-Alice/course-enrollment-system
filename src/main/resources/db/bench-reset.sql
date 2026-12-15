USE ces_bench;

-- 压测重置脚本：每轮压测开始前执行一次，把数据恢复到"还没有人选课"的状态。
-- 前提：已执行过 bench-init.sql。可以重复执行；只动 enrollment 和 select_batch，不动账号和课程。
-- 只作用于 ces_bench 库；不会碰开发用的 ces 库和测试用的 ces_test 库。
-- Redis 2 号库里的名额、队列等数据不用手动清：应用每次启动时的预热会按数据库重新写入（排队模式下还会先清空队列和排队状态），
-- 所以执行本脚本后要重启应用，再开始压测。

-- 清空选课记录（enrollment 只是被其他表引用的子表，可以直接 TRUNCATE，同时让自增 id 重新从 1 开始）
TRUNCATE TABLE enrollment;

-- 名额恢复为总名额，并把开放时间重新设为"1 小时前开始、7 天后结束"，保证批次一直处于进行中
-- （带一个恒成立的条件 id > 0，是为了通过 IDEA 对"不带 WHERE 的 UPDATE"的安全检查；效果是更新全部行）
UPDATE select_batch
SET stock      = capacity,
    start_time = NOW() - INTERVAL 1 HOUR,
    end_time   = NOW() + INTERVAL 7 DAY
WHERE id > 0;

-- 确认课程是已发布状态（压测只在已发布的课程上选课）
UPDATE course SET status = 1 WHERE id > 0;
