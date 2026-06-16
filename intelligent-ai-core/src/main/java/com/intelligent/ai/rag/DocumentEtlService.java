package com.intelligent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Lazy;

@Service
public class DocumentEtlService {

    private final VectorStore vectorStore;

    // @Lazy：推迟向量库连接到首次摄入，启动不强依赖 Redis/Milvus
    public DocumentEtlService(@Lazy VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    /** 解析 → 切块 → 打 metadata → 入向量库，返回 chunk 数。 */
    public int ingest(Long docId, Long kbId, Long userId, String filename, Path file) {
        TikaDocumentReader reader = new TikaDocumentReader(new FileSystemResource(file));
        List<Document> raw = reader.read();

        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(800)
                .withMinChunkSizeChars(350)
                .build();
        List<Document> split = splitter.apply(raw);

        // 重建每个 chunk，附加 metadata（kbId/docId/userId/filename 全部存字符串）
        List<Document> chunks = new ArrayList<>(split.size());
        for (Document c : split) {
            Map<String, Object> meta = new HashMap<>(c.getMetadata());
            meta.put("kbId", String.valueOf(kbId));
            meta.put("docId", String.valueOf(docId));
            meta.put("userId", String.valueOf(userId));
            meta.put("filename", filename);
            chunks.add(Document.builder().text(c.getText()).metadata(meta).build());
        }

        vectorStore.add(chunks);
        return chunks.size();
    }

    /** 删除某文档的所有向量（按 docId 过滤）。 */
    public void deleteByDoc(Long docId) {
        vectorStore.delete("docId == '" + docId + "'");
    }
}
