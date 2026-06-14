package com.intelligent.domain.dto.chat;

import com.intelligent.domain.entity.Conversation;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ConversationVO {

    private Long id;
    private String title;
    private String modelProvider;
    private String modelName;
    private LocalDateTime updatedTime;

    public static ConversationVO from(Conversation c) {
        ConversationVO vo = new ConversationVO();
        vo.setId(c.getId());
        vo.setTitle(c.getTitle());
        vo.setModelProvider(c.getModelProvider());
        vo.setModelName(c.getModelName());
        vo.setUpdatedTime(c.getUpdatedTime());
        return vo;
    }
}
