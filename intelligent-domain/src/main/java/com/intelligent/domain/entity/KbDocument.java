package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

/** 知识库文档（t_kb_document）：上传文件的元数据与异步解析状态。 */
@Data
public class KbDocument {
    private Long id;
    private Long kbId;
    private String filename;

    /** 本地存储相对路径，由 FileStorage 解析为绝对路径 */
    private String filePath;

    /** PARSING / READY / FAILED，异步摄入流程更新 */
    private String status;

    /** 切块入向量库的分块数，解析成功后回填 */
    private Integer chunkCount;

    /** 解析失败原因，最长 500 字，截断存储 */
    private String failReason;

    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
