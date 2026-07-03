CREATE TABLE IF NOT EXISTS t_user (
    id           BIGINT       NOT NULL PRIMARY KEY            COMMENT '主键，雪花 ID',
    username     VARCHAR(64)  NOT NULL                        COMMENT '登录名，唯一',
    password     VARCHAR(100) NOT NULL                        COMMENT 'BCrypt 加密后的密码哈希',
    nickname     VARCHAR(64)  NULL                            COMMENT '显示名，注册时缺省取 username',
    status       TINYINT      NOT NULL DEFAULT 1              COMMENT '账号状态：1 正常，非 1 禁用',
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                            COMMENT '创建时间',
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '用户表';
