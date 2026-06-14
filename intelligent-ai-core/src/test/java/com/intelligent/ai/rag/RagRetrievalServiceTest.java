package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.JedisPooled;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class RagRetrievalServiceTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis/redis-stack:latest"))
            .withExposedPorts(6379);

    private VectorStore vs() throws Exception {
        JedisPooled jedis = new JedisPooled(redis.getHost(), redis.getMappedPort(6379));
        RedisVectorStore store = RedisVectorStore.builder(jedis, new TestEmbeddingModel())
                .indexName("ret-test")
                .metadataFields(MetadataField.tag("kbId"), MetadataField.tag("docId"),
                        MetadataField.tag("userId"), MetadataField.text("filename"))
                .initializeSchema(true).build();
        store.afterPropertiesSet();
        store.add(List.of(
                new Document("用户A知识库内容：检索增强", Map.of("kbId", "1", "userId", "100", "filename", "a.txt")),
                new Document("用户B知识库内容：检索增强", Map.of("kbId", "2", "userId", "200", "filename", "b.txt"))));
        return store;
    }

    @Test
    void searchFiltersByKbAndUser() throws Exception {
        RagRetrievalService svc = new RagRetrievalService(vs(), new RagProperties());
        // 命中用户100的kb1
        List<RagRetrievalService.SearchHit> hits = svc.search(1L, 100L, "检索增强", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).filename()).isEqualTo("a.txt");

        // 用户100访问kb2（非其所有/不同kb）应过滤为空
        assertThat(svc.search(2L, 100L, "检索增强", 5)).isEmpty();
    }

    @Test
    void buildKbAdvisorNotNull() throws Exception {
        RagRetrievalService svc = new RagRetrievalService(vs(), new RagProperties());
        assertThat(svc.buildKbAdvisor(1L, 100L)).isNotNull();
    }
}
