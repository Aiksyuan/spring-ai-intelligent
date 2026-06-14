package com.intelligent.ai.rag;

import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RagRetrievalService {

    public record SearchHit(String content, String filename, Double score) {}

    private final VectorStore vectorStore;
    private final RagProperties props;

    public RagRetrievalService(VectorStore vectorStore, RagProperties props) {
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
