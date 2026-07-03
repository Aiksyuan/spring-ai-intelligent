package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/** 会话（t_conversation）：一次对话的容器，关联用户与所用模型。 */
@Data
public class Conversation {

    private Long id;
    private Long userId;
    private String title;

    /** 模型 provider，对应 app.ai.providers[].name，如 glm / deepseek */
    private String modelProvider;

    /** 模型名，对应 provider 下的 models[].name */
    private String modelName;

    /** 软删除标记，列表查询过滤 deleted = 0 */
    private Boolean deleted;

    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
