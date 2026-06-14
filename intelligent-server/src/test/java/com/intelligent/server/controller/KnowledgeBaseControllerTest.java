package com.intelligent.server.controller;

import com.intelligent.ai.rag.TestEmbeddingModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.awaitility.Awaitility.await;
import static java.time.Duration.ofSeconds;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/sql/schema.sql")
class KnowledgeBaseControllerTest {

    @Container @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis/redis-stack:latest"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("app.rag.vector-store.host", redis::getHost);
        r.add("app.rag.vector-store.port", () -> redis.getMappedPort(6379));
    }

    @TestConfiguration
    static class EmbedOverride {
        @Bean @Primary EmbeddingModel testEmbeddingModel() { return new TestEmbeddingModel(); }
    }

    @Autowired MockMvc mockMvc;

    private String token(String u) throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + u + "\",\"password\":\"password123\"}"));
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u + "\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void createUploadPollSearch() throws Exception {
        String t = token("kbuser");
        // 建知识库
        String created = mockMvc.perform(post("/api/kb").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"我的KB\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString();
        String kbId = JsonPath.read(created, "$.data.id");

        // 上传文档
        MockMultipartFile file = new MockMultipartFile("file", "note.txt", "text/plain",
                "检索增强生成 RAG 是把外部知识注入大模型的技术。".repeat(50).getBytes());
        String up = mockMvc.perform(multipart("/api/kb/" + kbId + "/documents").file(file)
                        .header("Authorization", "Bearer " + t))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString();
        String docId = JsonPath.read(up, "$.data.id");

        // 轮询文档状态变 READY
        await().atMost(ofSeconds(30)).pollInterval(ofSeconds(1)).untilAsserted(() -> {
            String docs = mockMvc.perform(get("/api/kb/" + kbId + "/documents")
                            .header("Authorization", "Bearer " + t))
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(docs).contains("READY");
        });

        // 检索调试接口命中
        mockMvc.perform(post("/api/kb/" + kbId + "/search").header("Authorization", "Bearer " + t)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"检索增强\",\"topK\":5}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    @Test
    void cannotAccessOthersKb() throws Exception {
        String owner = token("kbowner");
        String attacker = token("kbattacker");
        String created = mockMvc.perform(post("/api/kb").header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"私有KB\"}"))
                .andReturn().getResponse().getContentAsString();
        String kbId = JsonPath.read(created, "$.data.id");

        mockMvc.perform(get("/api/kb/" + kbId + "/documents").header("Authorization", "Bearer " + attacker))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
    }
}
