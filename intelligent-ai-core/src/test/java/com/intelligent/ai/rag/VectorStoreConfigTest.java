package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class VectorStoreConfigTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis/redis-stack:latest"))
            .withExposedPorts(6379);

    @Configuration
    static class EmbedConfig {
        @Bean
        EmbeddingModel embeddingModel() {
            return new TestEmbeddingModel();
        }
    }

    @Test
    void redisVectorStoreAddAndSearch() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(VectorStoreConfig.class))
                .withUserConfiguration(EmbedConfig.class)
                .withPropertyValues(
                        "app.rag.vector-store.type=redis",
                        "app.rag.vector-store.host=" + redis.getHost(),
                        "app.rag.vector-store.port=" + redis.getMappedPort(6379),
                        "app.rag.index-name=test-idx"
                )
                .run(context -> {
                    VectorStore vs = context.getBean(VectorStore.class);
                    vs.add(List.of(
                            new Document("Spring AI 检索增强生成很强大", Map.of("kbId", "1", "userId", "100")),
                            new Document("今天天气晴朗适合出游", Map.of("kbId", "2", "userId", "100"))));
                    List<Document> hits = vs.similaritySearch(
                            SearchRequest.builder().query("检索增强").topK(5)
                                    .filterExpression("kbId == '1'").build());
                    assertThat(hits).isNotEmpty();
                    // 过滤须排他：所有命中都应是 kbId==1，kbId==2 的文档不得出现
                    assertThat(hits).allMatch(d -> "1".equals(d.getMetadata().get("kbId")));
                });
    }
}
