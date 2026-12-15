USE ces_bench;

-- 压测对账脚本（只读，可随时执行）：一轮压测结束后检查有没有超卖、名额记录是否对得上。
-- 排队模式（async: true）下，要等队列里的任务全部落库之后再执行，否则 enrolled 还没到最终值。
-- 压测结束后，Redis 里的预减库存与数据库的对账要另外用 redis-cli 看（batch:stock:{批次id}）。

-- 1. 每个批次：总名额、剩余名额、实际选课人数，以及两项检查
--    stock_consistent = 1 表示 stock 等于 capacity 减 enrolled；no_oversell = 1 表示没有超卖
SELECT b.id                              AS batch_id,
       b.capacity,
       b.stock,
       COUNT(e.id)                       AS enrolled,
       b.capacity - COUNT(e.id)          AS expected_stock,
       b.stock = b.capacity - COUNT(e.id) AS stock_consistent,
       COUNT(e.id) <= b.capacity         AS no_oversell
FROM select_batch b
         LEFT JOIN enrollment e ON e.batch_id = b.id
GROUP BY b.id, b.capacity, b.stock;

-- 2. 重复选课检查：同一学生同一门课出现多次的记录（正常应该没有结果；有唯一索引兜底，这里是再确认一遍）
SELECT user_id, course_id, COUNT(*) AS times
FROM enrollment
GROUP BY user_id, course_id
HAVING COUNT(*) > 1;
