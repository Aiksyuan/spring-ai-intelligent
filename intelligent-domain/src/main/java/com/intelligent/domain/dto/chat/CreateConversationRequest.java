package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateConversationRequest {

    private String title;          // 可空，默认"新会话"

    @NotBlank(message = "provider 不能为空")
    private String provider;

    @NotBlank(message = "model 不能为空")
    private String model;
}
