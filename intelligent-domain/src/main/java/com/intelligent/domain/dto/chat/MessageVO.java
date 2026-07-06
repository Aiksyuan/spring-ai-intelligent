package com.intelligent.domain.dto.chat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intelligent.domain.entity.Message;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class MessageVO {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Long id;
    private String role;
    private String content;
    private String mediaUrl;
    private Boolean interrupted;
    private LocalDateTime createdTime;

    /** 当前用户的反馈：1=赞，-1=踩，null=无 */
    private Integer feedback;

    @JsonIgnore
    private String sourcesJson;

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

    @JsonProperty("sources")
    public List<Source> getSources() {
        if (sourcesJson == null || sourcesJson.isBlank()) return null;
        try {
            return MAPPER.readValue(sourcesJson, new TypeReference<List<Source>>() {});
        } catch (Exception e) {
            return null;
        }
    }

    @Data
    public static class Source {
        private int index;
        private String filename;
        private String excerpt;
    }
}
