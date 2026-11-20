USE ces;

-- 重建时暂时关闭外键检查，这样不用管删表顺序
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS enrollment;
DROP TABLE IF EXISTS select_batch;
DROP TABLE IF EXISTS course;
DROP TABLE IF EXISTS traffic_log;
DROP TABLE IF EXISTS sys_user;
SET FOREIGN_KEY_CHECKS = 1;

CREATE TABLE sys_user (
                          id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                          student_no  VARCHAR(20)  NOT NULL COMMENT '学号或管理员账号',
                          name        VARCHAR(50)  NOT NULL,
                          password    VARCHAR(64)  NOT NULL COMMENT '加密后的密码',
                          role        TINYINT      NOT NULL DEFAULT 0 COMMENT '0学生 1管理员',
                          grade       INT          NULL COMMENT '年级，如2024',
                          create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          UNIQUE KEY uk_student_no (student_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE course (
                        id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                        name        VARCHAR(100)  NOT NULL,
                        teacher     VARCHAR(50)   NOT NULL,
                        credit      DECIMAL(2,1)  NOT NULL,
                        status      TINYINT       NOT NULL DEFAULT 0 COMMENT '0草稿 1已发布',
                        create_time DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE select_batch (
                              id         BIGINT AUTO_INCREMENT PRIMARY KEY,
                              course_id  BIGINT       NOT NULL COMMENT '所属课程',
                              grade      INT          NOT NULL COMMENT '开放年级',
                              round_name VARCHAR(30)  NOT NULL COMMENT '轮次，如第一轮、补选',
                              start_time DATETIME     NOT NULL,
                              end_time   DATETIME     NOT NULL,
                              capacity   INT          NOT NULL COMMENT '本批次总名额',
                              stock      INT          NOT NULL COMMENT '本批次剩余名额',
                              UNIQUE KEY uk_course_grade_round (course_id, grade, round_name),
                              CONSTRAINT fk_batch_course FOREIGN KEY (course_id) REFERENCES course(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE enrollment (
                            id           BIGINT AUTO_INCREMENT PRIMARY KEY,
                            user_id      BIGINT       NOT NULL,
                            course_id    BIGINT       NOT NULL,
                            batch_id     BIGINT       NOT NULL,
                            request_time DATETIME(3)  NOT NULL COMMENT '请求到达时间',
                            finish_time  DATETIME(3)  NOT NULL COMMENT '处理完成时间',
                            UNIQUE KEY uk_user_course (user_id, course_id),
                            CONSTRAINT fk_enroll_user   FOREIGN KEY (user_id)   REFERENCES sys_user(id),
                            CONSTRAINT fk_enroll_course FOREIGN KEY (course_id) REFERENCES course(id),
                            CONSTRAINT fk_enroll_batch  FOREIGN KEY (batch_id)  REFERENCES select_batch(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE traffic_log (
                             id           BIGINT AUTO_INCREMENT PRIMARY KEY,
                             user_id      BIGINT       NOT NULL,
                             course_id    BIGINT       NOT NULL,
                             result       VARCHAR(20)  NOT NULL COMMENT 'SUCCESS/FULL/DUPLICATE/LIMITED',
                             request_time DATETIME(3)  NOT NULL,
                             KEY idx_request_time (request_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;