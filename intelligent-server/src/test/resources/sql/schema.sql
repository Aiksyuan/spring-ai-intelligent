CREATE TABLE IF NOT EXISTS t_user (
    id           BIGINT       NOT NULL PRIMARY KEY,
    username     VARCHAR(64)  NOT NULL,
    password     VARCHAR(100) NOT NULL,
    nickname     VARCHAR(64)  NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    system_prompt TEXT NULL COMMENT '全局 system prompt，为空则不注入',
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '用户表';

CREATE TABLE IF NOT EXISTS t_conversation (
    id             BIGINT       NOT NULL PRIMARY KEY,
    user_id        BIGINT       NOT NULL,
    title          VARCHAR(100) NOT NULL DEFAULT '新会话',
    model_provider VARCHAR(32)  NOT NULL,
    model_name     VARCHAR(64)  NOT NULL,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    created_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_user (user_id, deleted)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '会话表';

CREATE TABLE IF NOT EXISTS t_message (
    id              BIGINT      NOT NULL PRIMARY KEY,
    conversation_id BIGINT      NOT NULL,
    role            VARCHAR(16) NOT NULL,
    content         MEDIUMTEXT  NOT NULL,
    media_url       VARCHAR(512) NULL,
    token_usage     VARCHAR(128) NULL,
    interrupted     TINYINT     NOT NULL DEFAULT 0,
    sources_json  TEXT NULL COMMENT 'RAG 引用来源 JSON，格式：[{"index":1,"filename":"...","excerpt":"..."}]',
    created_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_conversation (conversation_id, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '消息表';

CREATE TABLE IF NOT EXISTS t_knowledge_base (
    id           BIGINT       NOT NULL PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(255) NULL,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库';

CREATE TABLE IF NOT EXISTS t_kb_document (
    id           BIGINT       NOT NULL PRIMARY KEY,
    kb_id        BIGINT       NOT NULL,
    filename     VARCHAR(255) NOT NULL,
    file_path    VARCHAR(512) NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'PARSING',
    chunk_count  INT          NULL,
    fail_reason  VARCHAR(512) NULL,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_kb (kb_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库文档';

CREATE TABLE IF NOT EXISTS t_message_feedback (
    id           BIGINT   NOT NULL PRIMARY KEY,
    message_id   BIGINT   NOT NULL,
    user_id      BIGINT   NOT NULL,
    value        TINYINT  NOT NULL,
    created_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_message_user (message_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息反馈';
