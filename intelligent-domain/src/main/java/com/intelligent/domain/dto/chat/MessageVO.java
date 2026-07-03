package com.intelligent.domain.dto.chat;

import com.intelligent.domain.entity.Message;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MessageVO {

    private Long id;
    private String role;
    private String content;
    private String mediaUrl;
    private Boolean interrupted;
    private LocalDateTime createdTime;

    /** 当前用户的反馈：1=赞，-1=踩，null=无 */
    private Integer feedback;

    public static MessageVO from(Message m) {
        MessageVO vo = new MessageVO();
        vo.setId(m.getId());
        vo.setRole(m.getRole());
        vo.setContent(m.getContent());
        vo.setMediaUrl(m.getMediaUrl());
        vo.setInterrupted(m.getInterrupted());
        vo.setCreatedTime(m.getCreatedTime());
        return vo;
    }
}
