package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import com.intelligent.ai.rag.DocumentEtlService;
import com.intelligent.ai.rag.FileStorage;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.domain.dto.kb.*;
import com.intelligent.domain.entity.KbDocument;
import com.intelligent.domain.entity.KnowledgeBase;
import com.intelligent.domain.mapper.KbDocumentMapper;
import com.intelligent.domain.mapper.KnowledgeBaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final KnowledgeBaseMapper kbMapper;
    private final KbDocumentMapper docMapper;
    private final FileStorage fileStorage;
    private final DocumentEtlService etlService;
    private final RagRetrievalService retrievalService;

    public KbVO create(CreateKbRequest req) {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setId(IdUtil.getSnowflakeNextId());
        kb.setUserId(UserContext.getUserId());
        kb.setName(req.getName());
        kb.setDescription(req.getDescription());
        kbMapper.insert(kb);
        return KbVO.from(kbMapper.selectById(kb.getId()));
    }

    public List<KbVO> list() {
        return kbMapper.listByUser(UserContext.getUserId()).stream().map(KbVO::from).toList();
    }

    public void delete(Long kbId) {
        verifyOwnership(kbId);
        for (KbDocument d : docMapper.listByKb(kbId)) {
            etlService.deleteByDoc(d.getId());
            docMapper.deleteById(d.getId());
        }
        kbMapper.deleteByIdAndUser(kbId, UserContext.getUserId());
    }

    public KbDocumentVO upload(Long kbId, MultipartFile file) {
        verifyOwnership(kbId);
        Long userId = UserContext.getUserId();
        String stored;
        try {
            stored = fileStorage.store(file.getOriginalFilename(), file.getInputStream());
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件读取失败");
        }
        KbDocument doc = new KbDocument();
        doc.setId(IdUtil.getSnowflakeNextId());
        doc.setKbId(kbId);
        doc.setFilename(file.getOriginalFilename());
        doc.setFilePath(stored);
        doc.setStatus("PARSING");
        docMapper.insert(doc);
        // 异步解析入库
        asyncIngest(doc.getId(), kbId, userId, doc.getFilename(), fileStorage.resolve(stored));
        return KbDocumentVO.from(docMapper.selectById(doc.getId()));
    }

    @Async
    public void asyncIngest(Long docId, Long kbId, Long userId, String filename, Path file) {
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

    public List<KbDocumentVO> listDocuments(Long kbId) {
        verifyOwnership(kbId);
        return docMapper.listByKb(kbId).stream().map(KbDocumentVO::from).toList();
    }

    public void deleteDocument(Long kbId, Long docId) {
        verifyOwnership(kbId);
        KbDocument doc = docMapper.selectById(docId);
        if (doc == null || !doc.getKbId().equals(kbId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        etlService.deleteByDoc(docId);
        docMapper.deleteById(docId);
    }

    public List<SearchHitVO> search(Long kbId, KbSearchRequest req) {
        verifyOwnership(kbId);
        return retrievalService.search(kbId, UserContext.getUserId(), req.getQuery(),
                req.getTopK() == null ? 5 : req.getTopK()).stream()
                .map(h -> { SearchHitVO v = new SearchHitVO();
                    v.setContent(h.content()); v.setFilename(h.filename()); v.setScore(h.score()); return v; })
                .toList();
    }

    public KnowledgeBase verifyOwnership(Long kbId) {
        KnowledgeBase kb = kbMapper.selectById(kbId);
        if (kb == null || !kb.getUserId().equals(UserContext.getUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在或无权访问");
        }
        return kb;
    }
}
