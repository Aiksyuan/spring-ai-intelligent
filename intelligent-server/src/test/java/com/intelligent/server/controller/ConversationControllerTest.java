package com.intelligent.server.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/sql/schema.sql")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ConversationControllerTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    MockMvc mockMvc;

    private String token(String username) throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"));
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    @Order(1)
    void createListRenameDelete() throws Exception {
        String token = token("conv_user");

        String created = mockMvc.perform(post("/api/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"我的会话\",\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");

        mockMvc.perform(get("/api/conversations").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("我的会话"));

        mockMvc.perform(put("/api/conversations/" + id)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"改名后\"}"))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/conversations").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data[0].title").value("改名后"));

        mockMvc.perform(delete("/api/conversations/" + id).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/conversations").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @Order(2)
    void cannotAccessOthersConversation() throws Exception {
        String owner = token("owner_user");
        String attacker = token("attacker_user");

        String created = mockMvc.perform(post("/api/conversations")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");

        // 攻击者改名 / 查消息 应失败（非 code 0）
        mockMvc.perform(put("/api/conversations/" + id)
                        .header("Authorization", "Bearer " + attacker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"篡改\"}"))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));

        mockMvc.perform(get("/api/conversations/" + id + "/messages")
                        .header("Authorization", "Bearer " + attacker))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));

        // 攻击者删除他人会话应失败
        mockMvc.perform(delete("/api/conversations/" + id)
                        .header("Authorization", "Bearer " + attacker))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));

        // 确认会话仍存在且归属 owner（owner 仍能查到）
        mockMvc.perform(get("/api/conversations").header("Authorization", "Bearer " + owner))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    @Order(3)
    void requiresAuth() throws Exception {
        mockMvc.perform(get("/api/conversations"))
                .andExpect(status().isUnauthorized());
    }
}
