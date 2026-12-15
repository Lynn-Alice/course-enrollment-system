USE ces_bench;

-- 压测初始化脚本：建好表之后只执行一次。
-- 前提：ces_bench 里已经建好表（执行 schema.sql，把它的第一行改成 USE ces_bench; 即可，和建 ces_test 的做法一样）。
-- 注意：本脚本不可重复执行（course 没有唯一约束，重复执行会多出重复课程，学号也会冲突）。
-- 需要重来时，先重建表（schema.sql，第一行同样改成 USE ces_bench;），再执行本脚本。
--
-- 数据规模：1 个管理员、1000 个虚构学生（bench0001 ～ bench1000，2024 级）、
--           1 门已发布课程、1 个 2024 级批次（总名额 100，1000 人抢 100 个名额）。
-- 所有压测账号使用同一个虚构口令 Bench#2026，仅用于压测，不对应任何真实身份。
-- 批次时间相对执行这一刻计算；之后每轮压测前执行 bench-reset.sql 会重新校正，不会过期。

-- 管理员
INSERT INTO sys_user (student_no, name, password, role, grade) VALUES
    ('bench_admin', '压测管理员', '$2a$10$qDZu2sbIpvSgwS2J008sP.2XPkPLQMCGxhIcY3JX0HSnxmqsFb4ii', 1, NULL);

-- 1000 个压测学生：用递归查询生成序号 1～1000
SET SESSION cte_max_recursion_depth = 1000;
INSERT INTO sys_user (student_no, name, password, role, grade)
WITH RECURSIVE seq (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 1000
)
SELECT CONCAT('bench', LPAD(n, 4, '0')),
       CONCAT('压测学生', LPAD(n, 4, '0')),
       '$2a$10$qDZu2sbIpvSgwS2J008sP.2XPkPLQMCGxhIcY3JX0HSnxmqsFb4ii',
       0,
       2024
FROM seq;

-- 课程（已发布）和批次（剩余名额 = 总名额）
INSERT INTO course (name, teacher, credit, status) VALUES ('压测课程', '压测教师', 3.0, 1);
INSERT INTO select_batch (course_id, grade, round_name, start_time, end_time, capacity, stock) VALUES
    (LAST_INSERT_ID(), 2024, '第一轮', NOW() - INTERVAL 1 HOUR, NOW() + INTERVAL 7 DAY, 100, 100);
