package com.intelligent.ai.rag;

import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RagRetrievalService {

    public record SearchHit(String content, String filename, Double score) {}

    private final VectorStore vectorStore;
    private final RagProperties props;

    // @Lazy：注入向量库代理，把真正的连接/建索引推迟到首次 RAG 使用，
    // 使应用（及无 RAG 的全上下文测试）启动时不强依赖 Redis/Milvus 可用。
    public RagRetrievalService(@Lazy VectorStore vectorStore, RagProperties props) {
        this.vectorStore = vectorStore;
        this.props = props;
    }

    private String filter(Long kbId, Long userId) {
        return "kbId == '" + kbId + "' && userId == '" + userId + "'";
    }

    public List<SearchHit> search(Long kbId, Long userId, String query, int topK) {
        List<Document> docs = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK)
                .filterExpression(filter(kbId, userId))
                .build());
        return docs.stream()
                .map(d -> new SearchHit(d.getText(),
                        String.valueOf(d.getMetadata().get("filename")),
                        d.getScore()))
                .toList();
    }

    public List<SearchHit> search(Long kbId, Long userId, String query) {
        return search(kbId, userId, query, props.getRetrieval().getTopK());
    }

    /** 构造带 kb+user 过滤的 RAG advisor，供 ChatService 在 kbId 存在时挂载。 */
    public QuestionAnswerAdvisor buildKbAdvisor(Long kbId, Long userId) {
        return QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder()
                        .topK(props.getRetrieval().getTopK())
                        .similarityThreshold(props.getRetrieval().getSimilarityThreshold())
                        .filterExpression(filter(kbId, userId))
                        .build())
                .build();
    }
}
