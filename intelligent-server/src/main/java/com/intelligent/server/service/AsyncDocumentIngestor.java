package com.intelligent.server.service;

import com.intelligent.ai.rag.DocumentEtlService;
import com.intelligent.domain.mapper.KbDocumentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * 独立 bean 承载异步文档摄入：解析→切块→向量化→更新状态。
 * 单独成 bean 是为了让 {@code @Async} 经 Spring 代理生效——若放在 KnowledgeBaseService
 * 内由 upload() 自调用会绕过代理变成同步执行，阻塞上传请求线程。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncDocumentIngestor {

    private final DocumentEtlService etlService;
    private final KbDocumentMapper docMapper;

    @Async
    public void ingest(Long docId, Long kbId, Long userId, String filename, Path file) {
        try {
            int chunks = etlService.ingest(docId, kbId, userId, filename, file);
            docMapper.updateStatus(docId, "READY", chunks, null);
        } catch (Exception e) {
            log.error("文档解析失败 docId={}", docId, e);
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            docMapper.updateStatus(docId, "FAILED", null,
                    reason.length() > 500 ? reason.substring(0, 500) : reason);
        }
    }
}
