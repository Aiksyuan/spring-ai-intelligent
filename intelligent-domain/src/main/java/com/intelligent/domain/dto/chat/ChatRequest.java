package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChatRequest {

    @NotNull(message = "会话 ID 不能为空")
    private Long conversationId;

    @NotBlank(message = "消息内容不能为空")
    private String content;

    @NotBlank(message = "provider 不能为空")
    private String provider;

    @NotBlank(message = "model 不能为空")
    private String model;

    private Long kbId;   // 可选：指定知识库做 RAG 检索增强
}
