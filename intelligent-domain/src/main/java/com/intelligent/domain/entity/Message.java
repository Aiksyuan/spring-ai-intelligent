package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Message {

    private Long id;
    private Long conversationId;
    private String role;          // user / assistant / system
    private String content;
    private String mediaUrl;
    private String tokenUsage;    // JSON 字符串：{"prompt":..,"completion":..}
    private Boolean interrupted;
    private LocalDateTime createdTime;
}
