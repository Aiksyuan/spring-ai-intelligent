package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.JedisPooled;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class DocumentEtlServiceTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis/redis-stack:latest"))
            .withExposedPorts(6379);

    private VectorStore vectorStore() throws Exception {
        JedisPooled jedis = new JedisPooled(redis.getHost(), redis.getMappedPort(6379));
        RedisVectorStore vs = RedisVectorStore.builder(jedis, new TestEmbeddingModel())
                .indexName("etl-test")
                .metadataFields(MetadataField.tag("kbId"), MetadataField.tag("docId"),
                        MetadataField.tag("userId"), MetadataField.text("filename"))
                .initializeSchema(true)
                .build();
        vs.afterPropertiesSet();
        return vs;
    }

    @Test
    void ingestSplitsTagsAndStores(@org.junit.jupiter.api.io.TempDir Path tmp) throws Exception {
        Path f = tmp.resolve("doc.txt");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200; i++) sb.append("这是第").append(i).append("段关于检索增强生成的内容。");
        Files.writeString(f, sb.toString());

        VectorStore vs = vectorStore();
        DocumentEtlService etl = new DocumentEtlService(vs);
        int chunks = etl.ingest(10L, 50L, 100L, "doc.txt", f);
        assertThat(chunks).isGreaterThan(0);

        // 按 kbId 过滤可检索到，且 metadata 带 docId/userId/filename
        List<Document> hits = vs.similaritySearch(SearchRequest.builder()
                .query("检索增强").topK(5).filterExpression("kbId == '50'").build());
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).getMetadata()).containsEntry("docId", "10").containsEntry("userId", "100");
        assertThat(hits.get(0).getMetadata().get("filename")).isEqualTo("doc.txt");

        // 不同 kbId 过滤不应命中
        List<Document> none = vs.similaritySearch(SearchRequest.builder()
                .query("检索增强").topK(5).filterExpression("kbId == '999'").build());
        assertThat(none).isEmpty();
    }
}
