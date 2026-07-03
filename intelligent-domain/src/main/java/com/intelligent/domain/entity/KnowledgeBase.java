package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

/** 知识库（t_knowledge_base）：用户的文档集合，RAG 检索的隔离单位。 */
@Data
public class KnowledgeBase {
    private Long id;
    private Long userId;
    private String name;
    private String description;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
