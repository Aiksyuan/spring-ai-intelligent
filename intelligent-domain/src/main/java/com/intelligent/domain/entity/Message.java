package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/** 消息（t_message）：会话内的一条用户或助手消息。 */
@Data
public class Message {

    private Long id;
    private Long conversationId;

    /** 消息角色：user / assistant / system */
    private String role;

    private String content;

    /** 多模态附件 URL，纯文本消息为空 */
    private String mediaUrl;

    /** JSON 字符串：{"prompt":..,"completion":..} */
    private String tokenUsage;

    /** 流式生成是否中断（出错或被用户终止） */
    private Boolean interrupted;

    private String sourcesJson;

    private LocalDateTime createdTime;
}
