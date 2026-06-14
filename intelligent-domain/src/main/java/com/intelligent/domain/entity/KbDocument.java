package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbDocument {
    private Long id;
    private Long kbId;
    private String filename;
    private String filePath;
    private String status;        // PARSING / READY / FAILED
    private Integer chunkCount;
    private String failReason;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
