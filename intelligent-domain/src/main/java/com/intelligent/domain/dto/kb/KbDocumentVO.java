package com.intelligent.domain.dto.kb;

import com.intelligent.domain.entity.KbDocument;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbDocumentVO {
    private Long id;
    private String filename;
    private String status;
    private Integer chunkCount;
    private String failReason;
    private LocalDateTime createdTime;

    public static KbDocumentVO from(KbDocument d) {
        KbDocumentVO vo = new KbDocumentVO();
        vo.setId(d.getId());
        vo.setFilename(d.getFilename());
        vo.setStatus(d.getStatus());
        vo.setChunkCount(d.getChunkCount());
        vo.setFailReason(d.getFailReason());
        vo.setCreatedTime(d.getCreatedTime());
        return vo;
    }
}
