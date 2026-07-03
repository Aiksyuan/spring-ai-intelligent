CREATE TABLE IF NOT EXISTS t_conversation (
    id             BIGINT       NOT NULL PRIMARY KEY          COMMENT '主键，雪花 ID',
    user_id        BIGINT       NOT NULL                      COMMENT '所属用户 ID',
    title          VARCHAR(100) NOT NULL DEFAULT '新会话'      COMMENT '会话标题',
    model_provider VARCHAR(32)  NOT NULL                      COMMENT '模型 provider，对应 app.ai.providers[].name',
    model_name     VARCHAR(64)  NOT NULL                      COMMENT '模型名，对应 provider 下的 models[].name',
    deleted        TINYINT      NOT NULL DEFAULT 0            COMMENT '软删除标记：0 正常，1 已删除',
    created_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                            COMMENT '创建时间',
    updated_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_user (user_id, deleted, updated_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '会话表';

CREATE TABLE IF NOT EXISTS t_message (
    id              BIGINT      NOT NULL PRIMARY KEY          COMMENT '主键，雪花 ID',
    conversation_id BIGINT      NOT NULL                      COMMENT '所属会话 ID',
    role            VARCHAR(16) NOT NULL                      COMMENT '消息角色：user / assistant / system',
    content         MEDIUMTEXT  NOT NULL                      COMMENT '消息正文',
    media_url       VARCHAR(512) NULL                         COMMENT '多模态附件 URL，纯文本消息为空',
    token_usage     VARCHAR(128) NULL                         COMMENT 'token 用量 JSON：{"prompt":..,"completion":..}',
    interrupted     TINYINT     NOT NULL DEFAULT 0            COMMENT '流式生成是否中断：0 否，1 是',
    created_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP                            COMMENT '创建时间',
    KEY idx_conversation (conversation_id, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '消息表';
