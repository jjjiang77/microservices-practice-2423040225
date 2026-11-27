SET NAMES utf8mb4;

USE shangxiaotao_user;

CREATE TABLE IF NOT EXISTS t_user
(
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户主键',
    student_id    VARCHAR(20)  NOT NULL COMMENT '学号，唯一标识校内身份',
    nickname      VARCHAR(32)  NOT NULL COMMENT '昵称',
    department    VARCHAR(40)  NULL COMMENT '院系',
    role          VARCHAR(16)  NOT NULL DEFAULT 'STUDENT' COMMENT '角色: STUDENT/ADMIN',
    password_hash VARCHAR(100) NULL COMMENT 'BCrypt 密码哈希，禁止存明文',
    credit_score  INT          NOT NULL DEFAULT 100 COMMENT '信用分',
    created_at    DATETIME(6)  NOT NULL COMMENT '创建时间',
    updated_at    DATETIME(6)  NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    CONSTRAINT uk_user_student_id UNIQUE (student_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '用户表';
