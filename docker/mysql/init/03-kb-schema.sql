CREATE TABLE IF NOT EXISTS t_knowledge_base (
    id           BIGINT       NOT NULL PRIMARY KEY            COMMENT '主键，雪花 ID',
    user_id      BIGINT       NOT NULL                        COMMENT '所属用户 ID',
    name         VARCHAR(64)  NOT NULL                        COMMENT '知识库名称',
    description  VARCHAR(255) NULL                            COMMENT '知识库描述',
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                            COMMENT '创建时间',
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_user (user_id, updated_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库';

CREATE TABLE IF NOT EXISTS t_kb_document (
    id           BIGINT       NOT NULL PRIMARY KEY            COMMENT '主键，雪花 ID',
    kb_id        BIGINT       NOT NULL                        COMMENT '所属知识库 ID',
    filename     VARCHAR(255) NOT NULL                        COMMENT '原始文件名',
    file_path    VARCHAR(512) NOT NULL                        COMMENT '本地存储相对路径，由 FileStorage 解析为绝对路径',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PARSING'      COMMENT '解析状态：PARSING / READY / FAILED',
    chunk_count  INT          NULL                            COMMENT '切块入向量库的分块数，解析成功后回填',
    fail_reason  VARCHAR(512) NULL                            COMMENT '解析失败原因，最长 500 字截断',
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP                            COMMENT '创建时间',
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_kb (kb_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库文档';
