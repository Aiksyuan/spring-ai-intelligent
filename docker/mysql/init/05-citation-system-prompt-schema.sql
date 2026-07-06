-- docker/mysql/init/05-citation-system-prompt-schema.sql
ALTER TABLE t_user
    ADD COLUMN system_prompt TEXT NULL COMMENT '全局 system prompt，为空则不注入';

ALTER TABLE t_message
    ADD COLUMN sources_json TEXT NULL COMMENT 'RAG 引用来源 JSON，格式：[{"index":1,"filename":"...","excerpt":"..."}]';
