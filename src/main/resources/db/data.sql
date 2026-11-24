USE ces;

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
INSERT INTO select_batch (course_id, grade, round_name, start_time, end_time, capacity, stock) VALUES
                                                                                                   (1, 2022, '第一轮', '2026-12-01 08:00:00', '2026-12-01 12:00:00', 30, 30),
                                                                                                   (1, 2023, '第一轮', '2026-12-01 13:00:00', '2026-12-01 17:00:00', 40, 40),
                                                                                                   (1, 2024, '第一轮', '2026-12-02 08:00:00', '2026-12-02 12:00:00', 50, 50),
                                                                                                   (2, 2023, '第一轮', '2026-12-02 13:00:00', '2026-12-02 17:00:00', 60, 60),
                                                                                                   (2, 2024, '补选',   '2026-12-03 08:00:00', '2026-12-03 12:00:00', 20, 20),
                                                                                                   (3, 2025, '第一轮', '2026-12-04 08:00:00', '2026-12-04 12:00:00', 40, 40);