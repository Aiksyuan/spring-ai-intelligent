package com.intelligent.ai.rag;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.rag")
public class RagProperties {
    private VectorStore vectorStore = new VectorStore();
    private Retrieval retrieval = new Retrieval();
    private String indexName = "intelligent-kb";

    @Data
    public static class VectorStore {
        private String type = "redis";
        private String host = "localhost";
        private int port = 16379;
        private String milvusHost = "localhost";
        private int milvusPort = 19530;
        private String collection = "intelligent_kb";
    }

    @Data
    public static class Retrieval {
        private int topK = 5;
        private double similarityThreshold = 0.5;
    }
}
