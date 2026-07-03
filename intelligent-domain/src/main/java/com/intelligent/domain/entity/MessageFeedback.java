package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

/** 消息反馈（t_message_feedback）：用户对单条消息的点赞或踩。 */
@Data
public class MessageFeedback {

    private Long id;

    /** 关联消息 ID */
    private Long messageId;

    /** 反馈用户 ID */
    private Long userId;

    /** 1=赞，-1=踩 */
    private Integer value;

    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
