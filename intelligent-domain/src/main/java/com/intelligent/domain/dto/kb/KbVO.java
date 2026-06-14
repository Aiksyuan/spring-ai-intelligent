package com.intelligent.domain.dto.kb;

import com.intelligent.domain.entity.KnowledgeBase;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbVO {
    private Long id;
    private String name;
    private String description;
    private LocalDateTime updatedTime;

    public static KbVO from(KnowledgeBase kb) {
        KbVO vo = new KbVO();
        vo.setId(kb.getId());
        vo.setName(kb.getName());
        vo.setDescription(kb.getDescription());
        vo.setUpdatedTime(kb.getUpdatedTime());
        return vo;
    }
}
