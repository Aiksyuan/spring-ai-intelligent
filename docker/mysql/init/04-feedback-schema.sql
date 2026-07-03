CREATE TABLE IF NOT EXISTS t_message_feedback (
    id           BIGINT   NOT NULL PRIMARY KEY         COMMENT '主键，雪花 ID',
    message_id   BIGINT   NOT NULL                     COMMENT '关联消息 ID',
    user_id      BIGINT   NOT NULL                     COMMENT '反馈用户 ID',
    value        TINYINT  NOT NULL                     COMMENT '1=赞，-1=踩',
    created_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP                             COMMENT '创建时间',
    updated_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_message_user (message_id, user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '消息反馈';
