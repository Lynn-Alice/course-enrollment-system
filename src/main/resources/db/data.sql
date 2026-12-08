USE ces;

-- 注意：本脚本不可重复执行（course 没有唯一约束，重复执行会多出重复课程）。
-- 需要重来时，先执行 schema.sql（会删表重建），再执行本脚本。

-- 测试账号，密码都是 123456
INSERT INTO sys_user (student_no, name, password, role, grade) VALUES
                                                                   ('admin',   '管理员',   '$2a$10$bmmd53Yl1.eovBkkBv7D1.R2nTFSw4hAzfO37b/Zs0quxlgu/N1u6', 1, NULL),
                                                                   ('2024001', '测试学生甲', '$2a$10$6f.l3tJ.Tic25zBDFVjaEOJ7M8DW1iZXLSDMoMUER2BzNH5csnpsK', 0, 2024),
                                                                   ('2024002', '测试学生乙', '$2a$10$yhpMS53L8SLwe5tHjJmNW.Qop.Xp8/SwQCx8G8UMKeqz6V5llXQ8a', 0, 2024),
                                                                   ('2025001', '测试学生丙', '$2a$10$EdBVgKdBrFu8cSpymcYT9OBM3mrYd2FM8nmxxudArKgOx.bCaIa9y', 0, 2025);

-- 课程：前两门已发布，第三门是草稿
INSERT INTO course (name, teacher, credit, status) VALUES
                                                       ('Java后端开发', '李老师', 3.0, 1),
                                                       ('数据库原理',   '王老师', 3.0, 1),
                                                       ('机器学习导论', '周老师', 3.0, 0);

-- 每门课的开放批次（剩余名额 = 总名额）
-- 时间都相对"执行本脚本的这一刻"计算，不会随日子过去而过期，三种状态都有：
--   已结束：前天的白天；进行中：1 小时前开始、7 天后结束；未开始：明天 08:00 起。
-- 2024 级的"进行中"批次是给学生甲、乙（2024 级）测试选课和排队用的；
-- Java后端开发在 2024 级有两个进行中的批次（第一轮、第二轮），用来测"同一门课其他批次显示本课程排队中"。
INSERT INTO select_batch (course_id, grade, round_name, start_time, end_time, capacity, stock) VALUES
                                                                                                   (1, 2022, '第一轮', CURDATE() - INTERVAL 2 DAY + INTERVAL 8 HOUR,  CURDATE() - INTERVAL 2 DAY + INTERVAL 12 HOUR, 30, 30),
                                                                                                   (1, 2023, '第一轮', CURDATE() - INTERVAL 2 DAY + INTERVAL 13 HOUR, CURDATE() - INTERVAL 2 DAY + INTERVAL 17 HOUR, 40, 40),
                                                                                                   (1, 2024, '第一轮', NOW() - INTERVAL 1 HOUR, NOW() + INTERVAL 7 DAY, 50, 50),
                                                                                                   (1, 2024, '第二轮', NOW() - INTERVAL 1 HOUR, NOW() + INTERVAL 7 DAY, 20, 20),
                                                                                                   (2, 2023, '第一轮', CURDATE() - INTERVAL 2 DAY + INTERVAL 13 HOUR, CURDATE() - INTERVAL 2 DAY + INTERVAL 17 HOUR, 60, 60),
                                                                                                   (2, 2024, '补选',   CURDATE() + INTERVAL 1 DAY + INTERVAL 8 HOUR,  CURDATE() + INTERVAL 1 DAY + INTERVAL 12 HOUR, 20, 20),
                                                                                                   (3, 2025, '第一轮', CURDATE() + INTERVAL 1 DAY + INTERVAL 8 HOUR,  CURDATE() + INTERVAL 1 DAY + INTERVAL 12 HOUR, 40, 40);
