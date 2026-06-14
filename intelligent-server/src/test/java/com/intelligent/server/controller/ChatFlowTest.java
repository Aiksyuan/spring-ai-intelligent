package com.intelligent.server.controller;

import com.intelligent.ai.model.ModelRouter;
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
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/sql/schema.sql")
class ChatFlowTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis/redis-stack:latest"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("app.rag.vector-store.host", redis::getHost);
        r.add("app.rag.vector-store.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    MockMvc mockMvc;

    @TestConfiguration
    static class MockModelConfig {
        @Bean
        @Primary
        EmbeddingModel testEmbeddingModel() { return new TestEmbeddingModel(); }

        @Bean
        @Primary
        ModelRouter mockModelRouter() {
            ChatModel chatModel = mock(ChatModel.class);
            Flux<ChatResponse> cannedFlux = Flux.just(
                    new ChatResponse(List.of(new Generation(new AssistantMessage("你好")))),
                    new ChatResponse(List.of(new Generation(new AssistantMessage("，世界")))));
            when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                    .thenReturn(cannedFlux);
            ChatClient chatClient = ChatClient.create(chatModel);

            ModelRouter router = mock(ModelRouter.class);
            when(router.route(any(), any())).thenReturn(chatClient);
            when(router.listModels()).thenReturn(List.of(
                    new com.intelligent.ai.model.ModelInfo("glm", "glm-5.1", true, true),
                    new com.intelligent.ai.model.ModelInfo("minimax", "minimax-3", false, true)));
            return router;
        }
    }

    private String token(String username) throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"));
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void modelsEndpointListsConfigured() throws Exception {
        String token = token("model_user");
        mockMvc.perform(get("/api/models").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("glm-5.1")));
    }

    @Test
    void chatStreamReturnsSseAndPersists() throws Exception {
        String token = token("chat_user");
        // 建会话
        String created = mockMvc.perform(post("/api/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andReturn().getResponse().getContentAsString();
        String convId = JsonPath.read(created, "$.data.id");

        // SSE 流式问答（异步：先拿 mvcResult 再 asyncDispatch）
        MvcResult mvcResult = mockMvc.perform(post("/api/chat/stream")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":" + convId + ",\"content\":\"在吗\",\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String sse = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(sse).contains("event:message").contains("你好").contains("event:done");

        // 落库验证：该会话消息含 user + assistant 全文
        String msgs = mockMvc.perform(get("/api/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        assertThat(msgs).contains("在吗").contains("你好，世界");
    }

    @Test
    void chatStreamRequiresAuth() throws Exception {
        mockMvc.perform(post("/api/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":1,\"content\":\"x\",\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andExpect(status().isUnauthorized());
    }
}
