# 引用溯源 + System Prompt 配置 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为用户提供全局 system prompt 配置入口，并在 RAG 场景下让模型用 [1][2] 内联引用来源并在消息下方展示脚注。

**Architecture:** System prompt 存 `t_user.system_prompt`，每次 stream 请求从 DB 取出并注入 `.system()`。RAG 场景替换 `QuestionAnswerAdvisor` 为手动调 `RagRetrievalService.search()`，citation 系统消息用完整 chunk，`sources_json` 存截断 excerpt，`done` SSE 事件携带 sources 数组。

**Tech Stack:** Spring Boot 3 / MyBatis annotation / Spring AI 1.1 / Testcontainers / Vue 3 + Pinia + Element Plus

---

## 文件结构

**新建：**
- `docker/mysql/init/05-citation-system-prompt-schema.sql` — 生产 DDL (ALTER TABLE)
- `intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsVO.java`
- `intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsRequest.java`
- `intelligent-server/src/main/java/com/intelligent/server/controller/UserSettingsController.java`
- `intelligent-server/src/test/java/com/intelligent/server/controller/UserSettingsControllerTest.java`
- `intelligent-web-ui/src/views/SettingsView.vue`
- `intelligent-web-ui/src/api/user.js`

**修改：**
- `intelligent-domain/src/main/java/com/intelligent/domain/entity/User.java` — 加 `systemPrompt`
- `intelligent-domain/src/main/java/com/intelligent/domain/entity/Message.java` — 加 `sourcesJson`
- `intelligent-domain/src/main/java/com/intelligent/domain/mapper/UserMapper.java` — 加 `updateSystemPrompt`
- `intelligent-domain/src/main/java/com/intelligent/domain/mapper/MessageMapper.java` — INSERT 加 `sources_json`
- `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/MessageVO.java` — 加 `Source` + `getSources()`
- `intelligent-ai-core/src/main/java/com/intelligent/ai/rag/RagRetrievalService.java` — 加无参 `search()` 重载
- `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/ChatService.java` — 全面改写 RAG 分支
- `intelligent-ai-core/src/test/java/com/intelligent/ai/chat/ChatServiceTest.java` — 更新签名 + 新 RAG 测试
- `intelligent-ai-core/src/test/java/com/intelligent/ai/chat/ChatServiceRagTest.java` — 替换为 search() 断言
- `intelligent-server/src/main/java/com/intelligent/server/controller/ChatController.java` — 注入 UserMapper，传 systemPrompt
- `intelligent-server/src/test/resources/sql/schema.sql` — 新增两列
- `intelligent-web-ui/src/router/index.js` — 加 `/settings` 路由
- `intelligent-web-ui/src/components/ConversationList.vue` — 加设置链接
- `intelligent-web-ui/src/stores/auth.js` — 加 loadSettings/saveSettings
- `intelligent-web-ui/src/stores/conversation.js` — replaceLastAssistantId 支持 sources
- `intelligent-web-ui/src/views/ChatView.vue` — onDone 传 sources
- `intelligent-web-ui/src/components/MessageList.vue` — 渲染脚注

---

### Task 1: DDL — t_user.system_prompt + t_message.sources_json

**Files:**
- Create: `docker/mysql/init/05-citation-system-prompt-schema.sql`
- Modify: `intelligent-server/src/test/resources/sql/schema.sql`

- [ ] **Step 1: 创建 Docker init SQL**

```sql
-- docker/mysql/init/05-citation-system-prompt-schema.sql
ALTER TABLE t_user
    ADD COLUMN system_prompt TEXT NULL COMMENT '全局 system prompt，为空则不注入';

ALTER TABLE t_message
    ADD COLUMN sources_json TEXT NULL COMMENT 'RAG 引用来源 JSON，格式：[{"index":1,"filename":"...","excerpt":"..."}]';
```

- [ ] **Step 2: 更新测试 schema（在 CREATE TABLE 里追加列）**

在 `intelligent-server/src/test/resources/sql/schema.sql` 的 `t_user` 建表末尾（`UNIQUE KEY` 前）加列：

```sql
    system_prompt TEXT NULL,
```

在 `t_message` 建表末尾（`KEY idx_conversation` 前）加列：

```sql
    sources_json  TEXT NULL,
```

完整的 `t_user` 和 `t_message` 建表语句结果：

```sql
CREATE TABLE IF NOT EXISTS t_user (
    id            BIGINT       NOT NULL PRIMARY KEY,
    username      VARCHAR(64)  NOT NULL,
    password      VARCHAR(100) NOT NULL,
    nickname      VARCHAR(64)  NULL,
    status        TINYINT      NOT NULL DEFAULT 1,
    system_prompt TEXT         NULL,
    created_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '用户表';

CREATE TABLE IF NOT EXISTS t_message (
    id              BIGINT       NOT NULL PRIMARY KEY,
    conversation_id BIGINT       NOT NULL,
    role            VARCHAR(16)  NOT NULL,
    content         MEDIUMTEXT   NOT NULL,
    media_url       VARCHAR(512) NULL,
    token_usage     VARCHAR(128) NULL,
    interrupted     TINYINT      NOT NULL DEFAULT 0,
    sources_json    TEXT         NULL,
    created_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_conversation (conversation_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '消息表';
```

- [ ] **Step 3: 在运行中的 MySQL 手动执行 ALTER**

```bash
mysql -h 127.0.0.1 -P 13306 -u root -proot123 intelligent -e "
ALTER TABLE t_user ADD COLUMN system_prompt TEXT NULL;
ALTER TABLE t_message ADD COLUMN sources_json TEXT NULL;
"
```

Expected: 无报错，执行成功。

- [ ] **Step 4: Commit**

```bash
git add docker/mysql/init/05-citation-system-prompt-schema.sql \
        intelligent-server/src/test/resources/sql/schema.sql
git commit -m "feat: add system_prompt to t_user and sources_json to t_message"
```

---

### Task 2: 领域层 — 实体、Mapper、DTOs

**Files:**
- Modify: `intelligent-domain/src/main/java/com/intelligent/domain/entity/User.java`
- Modify: `intelligent-domain/src/main/java/com/intelligent/domain/entity/Message.java`
- Modify: `intelligent-domain/src/main/java/com/intelligent/domain/mapper/UserMapper.java`
- Modify: `intelligent-domain/src/main/java/com/intelligent/domain/mapper/MessageMapper.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsVO.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsRequest.java`

- [ ] **Step 1: User.java 加 systemPrompt 字段**

在 `updatedTime` 字段后追加：

```java
/** 全局 system prompt，为空则不注入 */
private String systemPrompt;
```

- [ ] **Step 2: Message.java 加 sourcesJson 字段**

在 `interrupted` 字段后追加：

```java
/** RAG 引用来源 JSON，格式：[{"index":1,"filename":"...","excerpt":"..."}] */
private String sourcesJson;
```

- [ ] **Step 3: UserMapper.java 加 updateSystemPrompt**

加 import 和方法：

```java
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
```

```java
@Update("UPDATE t_user SET system_prompt = #{systemPrompt} WHERE id = #{id}")
int updateSystemPrompt(@Param("id") Long id, @Param("systemPrompt") String systemPrompt);
```

注意：`selectById` 已存在，无需重复添加。

- [ ] **Step 4: MessageMapper.java 更新 INSERT，加 sources_json**

将 `insert` 方法的 SQL 改为：

```java
@Insert("INSERT INTO t_message(id, conversation_id, role, content, media_url, token_usage, interrupted, sources_json) " +
        "VALUES(#{id}, #{conversationId}, #{role}, #{content}, #{mediaUrl}, #{tokenUsage}, #{interrupted}, #{sourcesJson})")
int insert(Message message);
```

- [ ] **Step 5: 创建 UserSettingsVO**

```java
// intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsVO.java
package com.intelligent.domain.dto.user;

import lombok.Data;

@Data
public class UserSettingsVO {
    private String systemPrompt;
}
```

- [ ] **Step 6: 创建 UserSettingsRequest**

```java
// intelligent-domain/src/main/java/com/intelligent/domain/dto/user/UserSettingsRequest.java
package com.intelligent.domain.dto.user;

import lombok.Data;

@Data
public class UserSettingsRequest {
    private String systemPrompt;  // null 或空串均代表清空
}
```

- [ ] **Step 7: Commit**

```bash
git add intelligent-domain/
git commit -m "feat: add systemPrompt/sourcesJson fields, updateSystemPrompt mapper, settings DTOs"
```

---

### Task 3: MessageVO — Source 内部类 + getSources()

**Files:**
- Modify: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/MessageVO.java`

- [ ] **Step 1: 在 MessageVO 中添加必要 import**

```java
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import java.util.List;
```

- [ ] **Step 2: 添加 Source 内部类**

在类末尾、`from()` 方法之前添加：

```java
@Data
public static class Source {
    private int index;
    private String filename;
    private String excerpt;
}
```

- [ ] **Step 3: 添加 sourcesJson 字段和 getSources() getter**

在 `feedback` 字段后添加：

```java
@JsonIgnore
private String sourcesJson;   // MyBatis 通过 SELECT m.* 映射，序列化时由 getSources() 代替输出

@JsonProperty("sources")
public List<Source> getSources() {
    if (sourcesJson == null || sourcesJson.isBlank()) return null;
    try {
        return new ObjectMapper().readValue(sourcesJson, new TypeReference<List<Source>>() {});
    } catch (Exception e) {
        return null;
    }
}
```

- [ ] **Step 4: Commit**

```bash
git add intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/MessageVO.java
git commit -m "feat: add Source inner class and getSources() to MessageVO for citation rendering"
```

---

### Task 4: RagRetrievalService + ChatService 重写

**Files:**
- Modify: `intelligent-ai-core/src/main/java/com/intelligent/ai/rag/RagRetrievalService.java`
- Modify: `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/ChatService.java`

- [ ] **Step 1: 先写 ChatServiceRagTest（替换旧测试）**

完整替换 `intelligent-ai-core/src/test/java/com/intelligent/ai/chat/ChatServiceRagTest.java`：

```java
package com.intelligent.ai.chat;

import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceRagTest {

    @Mock ModelRouter modelRouter;
    @Mock MessageMapper messageMapper;
    @Mock RagRetrievalService ragRetrievalService;
    @Mock ChatModel chatModel;

    private ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Test
    void callsSearchWhenKbIdPresent() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("答案")));
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.search(eq(50L), eq(100L), anyString()))
                .thenReturn(List.of(new RagRetrievalService.SearchHit("内容片段", "file.pdf", 0.9)));

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        List<ServerSentEvent<String>> events =
                service.stream("glm", "glm-5.1", 500L, "问题", 100L, 50L, null).collectList().block();

        verify(ragRetrievalService).search(50L, 100L, "问题");
        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event())
                && e.data() != null && e.data().contains("sources"));
    }

    @Test
    void noSearchWhenKbIdNull() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("答案")));
        when(modelRouter.route(any(), any())).thenReturn(client);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        service.stream("glm", "glm-5.1", 501L, "问题", 100L, null, null).collectList().block();

        verify(ragRetrievalService, never()).search(any(), any(), any());
    }

    @Test
    void emptySearchResults_noCitationInDone() {
        ChatClient client = ChatClient.create(chatModel);
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("不知道")));
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.search(any(), any(), any())).thenReturn(List.of());

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        List<ServerSentEvent<String>> events =
                service.stream("glm", "glm-5.1", 502L, "问题", 100L, 50L, null).collectList().block();

        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event())
                && e.data() != null && !e.data().contains("sources"));
    }
}
```

- [ ] **Step 2: 运行测试，确认全部 FAIL（方法签名不对）**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -pl intelligent-ai-core test -Dtest=ChatServiceRagTest -DskipTests=false 2>&1 | tail -20
```

Expected: FAIL，编译错误或测试失败（stream() 方法签名不匹配）。

- [ ] **Step 3: RagRetrievalService 加无参重载**

在 `search(Long kbId, Long userId, String query, int topK)` 方法后添加：

```java
/** 使用配置文件中的 topK 进行检索，供 ChatService 调用。 */
public List<SearchHit> search(Long kbId, Long userId, String query) {
    return search(kbId, userId, query, props.getRetrieval().getTopK());
}
```

- [ ] **Step 4: ChatService 完整改写**

完整替换 `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/ChatService.java`：

```java
package com.intelligent.ai.chat;

import cn.hutool.core.util.IdUtil;
import com.intelligent.ai.model.ModelRouter;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ChatService {

    private final ModelRouter modelRouter;
    private final MessageMapper messageMapper;
    private final RagRetrievalService ragRetrievalService;

    public ChatService(ModelRouter modelRouter, MessageMapper messageMapper,
                       RagRetrievalService ragRetrievalService) {
        this.modelRouter = modelRouter;
        this.messageMapper = messageMapper;
        this.ragRetrievalService = ragRetrievalService;
    }

    public Flux<ServerSentEvent<String>> stream(String provider, String model,
                                                Long conversationId, String content,
                                                Long userId, Long kbId,
                                                String systemPrompt) {
        return Flux.defer(() -> {
            insertMessage(conversationId, "user", content, null, false, null);

            StringBuilder full = new StringBuilder();
            long assistantId = IdUtil.getSnowflakeNextId();
            AtomicReference<ChatResponse> last = new AtomicReference<>();

            // RAG: 手动检索，空结果降级为普通对话
            List<RagRetrievalService.SearchHit> hits =
                    kbId != null ? ragRetrievalService.search(kbId, userId, content) : List.of();

            String combinedSystem = buildCombinedSystem(systemPrompt, hits);
            String sourcesJson = hits.isEmpty() ? null : buildSourcesJson(hits);

            var spec = modelRouter.route(provider, model)
                    .prompt()
                    .user(content)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(conversationId)));
            if (combinedSystem != null) {
                spec = spec.system(combinedSystem);
            }

            Flux<ServerSentEvent<String>> body = spec
                    .stream()
                    .chatResponse()
                    .mapNotNull(resp -> {
                        last.set(resp);
                        String delta = resp.getResult() != null && resp.getResult().getOutput() != null
                                ? resp.getResult().getOutput().getText() : null;
                        if (delta == null || delta.isEmpty()) return null;
                        full.append(delta);
                        return sse(SseEvent.MESSAGE, delta);
                    });

            return body
                    .concatWith(Flux.defer(() -> {
                        String usageJson = usageJson(last.get());
                        insertMessage(conversationId, "assistant", full.toString(), usageJson, false, sourcesJson);
                        return Flux.just(sse(SseEvent.DONE, doneJson(assistantId, last.get(), sourcesJson)));
                    }))
                    .onErrorResume(err -> {
                        insertMessage(conversationId, "assistant", full.toString(), null, true, sourcesJson);
                        return Flux.just(sse(SseEvent.ERROR, errorJson(assistantId, err)));
                    });
        });
    }

    // 合并用户 system prompt 与 RAG citation 指令
    private static String buildCombinedSystem(String userSystem, List<RagRetrievalService.SearchHit> hits) {
        String citation = hits.isEmpty() ? null : buildCitationSystem(hits);
        if (userSystem != null && !userSystem.isBlank() && citation != null) {
            return userSystem.strip() + "\n\n" + citation;
        } else if (citation != null) {
            return citation;
        } else if (userSystem != null && !userSystem.isBlank()) {
            return userSystem.strip();
        }
        return null;
    }

    private static String buildCitationSystem(List<RagRetrievalService.SearchHit> hits) {
        StringBuilder sb = new StringBuilder(
                "以下是检索到的参考资料，请根据其内容回答用户问题，并在回答中用 [1]、[2] 等标注引用来源编号。" +
                "若资料中无相关信息，请直接说明。\n\n");
        for (int i = 0; i < hits.size(); i++) {
            sb.append("[").append(i + 1).append("] 文件名：").append(hits.get(i).filename()).append("\n");
            sb.append("内容：").append(hits.get(i).content()).append("\n\n");
        }
        return sb.toString().trim();
    }

    // 构造存入 DB 和 done 事件的 sources JSON（excerpt 截断 200 字）
    private static String buildSourcesJson(List<RagRetrievalService.SearchHit> hits) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) sb.append(",");
            String excerpt = hits.get(i).content();
            if (excerpt.length() > 200) excerpt = excerpt.substring(0, 200);
            sb.append("{\"index\":").append(i + 1)
              .append(",\"filename\":").append(jsonString(hits.get(i).filename()))
              .append(",\"excerpt\":").append(jsonString(excerpt))
              .append("}");
        }
        return sb.append("]").toString();
    }

    private void insertMessage(Long convId, String role, String content,
                               String usage, boolean interrupted, String sourcesJson) {
        Message m = new Message();
        m.setId(IdUtil.getSnowflakeNextId());
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        m.setSourcesJson(sourcesJson);
        messageMapper.insert(m);
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    private static String usageJson(ChatResponse resp) {
        if (resp == null || resp.getMetadata() == null || resp.getMetadata().getUsage() == null) return null;
        var u = resp.getMetadata().getUsage();
        return "{\"prompt\":" + u.getPromptTokens() + ",\"completion\":" + u.getCompletionTokens() + "}";
    }

    private static String doneJson(long messageId, ChatResponse resp, String sourcesJson) {
        String usage = usageJson(resp);
        String sources = sourcesJson != null ? ",\"sources\":" + sourcesJson : "";
        return "{\"messageId\":\"" + messageId + "\",\"usage\":" + (usage == null ? "null" : usage) + sources + "}";
    }

    private static String errorJson(long messageId, Throwable err) {
        String msg = "对话生成失败：" + (err.getMessage() == null ? err.getClass().getSimpleName() : err.getMessage());
        return "{\"messageId\":\"" + messageId + "\",\"error\":" + jsonString(msg) + "}";
    }

    private static String jsonString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
```

- [ ] **Step 5: 更新 ChatServiceTest — 签名加第 7 个参数 null**

在 `ChatServiceTest.java` 中，所有 `service.stream(...)` 调用末尾加 `, null`（systemPrompt）：

```java
// 改前
service.stream("glm", "glm-5.1", 500L, "在吗", 100L, null)
// 改后
service.stream("glm", "glm-5.1", 500L, "在吗", 100L, null, null)
```

共两处，两个测试方法各一处。

- [ ] **Step 6: 运行所有 ai-core 测试，确认全部 PASS**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -pl intelligent-common,intelligent-domain,intelligent-ai-core test 2>&1 | tail -20
```

Expected: `BUILD SUCCESS`，所有测试通过。

- [ ] **Step 7: Commit**

```bash
git add intelligent-ai-core/ intelligent-domain/src/main/java/com/intelligent/domain/entity/Message.java \
        intelligent-domain/src/main/java/com/intelligent/domain/mapper/MessageMapper.java
git commit -m "feat: replace QuestionAnswerAdvisor with manual RAG + citation prompt + sources in done event"
```

---

### Task 5: UserSettingsController

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/controller/UserSettingsController.java`
- Create: `intelligent-server/src/test/java/com/intelligent/server/controller/UserSettingsControllerTest.java`

- [ ] **Step 1: 先写测试**

```java
// intelligent-server/src/test/java/com/intelligent/server/controller/UserSettingsControllerTest.java
package com.intelligent.server.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/sql/schema.sql")
class UserSettingsControllerTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired MockMvc mockMvc;

    private String token(String username) throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"pass123\"}"));
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"pass123\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    @Test
    void getSettings_returnsNullByDefault() throws Exception {
        String token = token("settings_user1");
        mockMvc.perform(get("/api/user/settings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.systemPrompt").isEmpty());
    }

    @Test
    void saveAndGetSettings_roundTrip() throws Exception {
        String token = token("settings_user2");

        mockMvc.perform(put("/api/user/settings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemPrompt\":\"你是一名专业助手\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/user/settings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.systemPrompt").value("你是一名专业助手"));
    }

    @Test
    void clearSettings_setsNull() throws Exception {
        String token = token("settings_user3");

        mockMvc.perform(put("/api/user/settings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemPrompt\":\"初始\"}"));

        mockMvc.perform(put("/api/user/settings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemPrompt\":null}"))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/user/settings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.systemPrompt").isEmpty());
    }

    @Test
    void requiresAuth() throws Exception {
        mockMvc.perform(get("/api/user/settings"))
                .andExpect(status().isUnauthorized());
    }
}
```

- [ ] **Step 2: 运行测试，确认 FAIL（Controller 不存在）**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -pl intelligent-server test -Dtest=UserSettingsControllerTest 2>&1 | tail -20
```

Expected: FAIL，编译错误。

- [ ] **Step 3: 实现 UserSettingsController**

```java
// intelligent-server/src/main/java/com/intelligent/server/controller/UserSettingsController.java
package com.intelligent.server.controller;

import com.intelligent.common.context.UserContext;
import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.user.UserSettingsRequest;
import com.intelligent.domain.dto.user.UserSettingsVO;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserSettingsController {

    private final UserMapper userMapper;

    @GetMapping("/settings")
    public Result<UserSettingsVO> getSettings() {
        User user = userMapper.selectById(UserContext.getUserId());
        UserSettingsVO vo = new UserSettingsVO();
        vo.setSystemPrompt(user != null ? user.getSystemPrompt() : null);
        return Result.ok(vo);
    }

    @PutMapping("/settings")
    public Result<Void> saveSettings(@RequestBody UserSettingsRequest req) {
        userMapper.updateSystemPrompt(UserContext.getUserId(), req.getSystemPrompt());
        return Result.ok();
    }
}
```

- [ ] **Step 4: 运行测试，确认 PASS**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -pl intelligent-common,intelligent-domain,intelligent-server test -Dtest=UserSettingsControllerTest 2>&1 | tail -20
```

Expected: `BUILD SUCCESS`。

- [ ] **Step 5: Commit**

```bash
git add intelligent-server/src/main/java/com/intelligent/server/controller/UserSettingsController.java \
        intelligent-server/src/test/java/com/intelligent/server/controller/UserSettingsControllerTest.java \
        intelligent-domain/src/main/java/com/intelligent/domain/dto/user/
git commit -m "feat: UserSettingsController GET/PUT /api/user/settings with tests"
```

---

### Task 6: ChatController 注入 systemPrompt

**Files:**
- Modify: `intelligent-server/src/main/java/com/intelligent/server/controller/ChatController.java`

- [ ] **Step 1: 修改 ChatController**

完整替换为：

```java
package com.intelligent.server.controller;

import com.intelligent.ai.chat.ChatService;
import com.intelligent.common.context.UserContext;
import com.intelligent.domain.dto.chat.ChatRequest;
import com.intelligent.domain.entity.User;
import com.intelligent.domain.mapper.UserMapper;
import com.intelligent.server.service.ConversationService;
import com.intelligent.server.service.KnowledgeBaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final ConversationService conversationService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final UserMapper userMapper;

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody @Valid ChatRequest req) {
        Long userId = UserContext.getUserId();
        conversationService.verifyOwnership(req.getConversationId());
        if (req.getKbId() != null) {
            knowledgeBaseService.verifyOwnership(req.getKbId());
        }
        User user = userMapper.selectById(userId);
        String systemPrompt = user != null ? user.getSystemPrompt() : null;
        return chatService.stream(req.getProvider(), req.getModel(),
                req.getConversationId(), req.getContent(), userId, req.getKbId(), systemPrompt);
    }
}
```

- [ ] **Step 2: 运行 server 全量测试，确认不破坏现有测试**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -pl intelligent-common,intelligent-domain,intelligent-ai-core,intelligent-server test 2>&1 | tail -30
```

Expected: `BUILD SUCCESS`。

- [ ] **Step 3: Commit**

```bash
git add intelligent-server/src/main/java/com/intelligent/server/controller/ChatController.java
git commit -m "feat: ChatController loads user systemPrompt and passes to ChatService"
```

---

### Task 7: 前端设置页

**Files:**
- Create: `intelligent-web-ui/src/api/user.js`
- Create: `intelligent-web-ui/src/views/SettingsView.vue`
- Modify: `intelligent-web-ui/src/stores/auth.js`
- Modify: `intelligent-web-ui/src/router/index.js`
- Modify: `intelligent-web-ui/src/components/ConversationList.vue`

- [ ] **Step 1: 创建 api/user.js**

```js
// intelligent-web-ui/src/api/user.js
import client from './client.js';

export const getSettings = () => client.get('/user/settings');
export const saveSettings = (systemPrompt) => client.put('/user/settings', { systemPrompt });
```

- [ ] **Step 2: auth.js 加 loadSettings/saveSettings**

在 `logout` action 后追加：

```js
async loadSettings() {
  const { getSettings } = await import('../api/user.js');
  const data = await getSettings();
  this.systemPrompt = data.systemPrompt ?? '';
},
async saveSettings(systemPrompt) {
  const { saveSettings } = await import('../api/user.js');
  await saveSettings(systemPrompt);
  this.systemPrompt = systemPrompt;
},
```

同时在 `state` 中加：

```js
systemPrompt: '',
```

- [ ] **Step 3: 创建 SettingsView.vue**

```vue
<!-- intelligent-web-ui/src/views/SettingsView.vue -->
<template>
  <div class="settings-wrap">
    <div class="settings-card">
      <h2 class="title">设置</h2>
      <el-form label-position="top">
        <el-form-item label="全局 System Prompt">
          <el-input
            v-model="systemPrompt"
            type="textarea"
            :rows="8"
            :maxlength="2000"
            show-word-limit
            placeholder="设置模型的角色与行为，如：你是一名专业的法律顾问，回答需严谨、引用具体条款..."
          />
        </el-form-item>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { useAuthStore } from '../stores/auth.js';

const auth = useAuthStore();
const systemPrompt = ref('');
const saving = ref(false);

onMounted(async () => {
  await auth.loadSettings();
  systemPrompt.value = auth.systemPrompt;
});

async function onSave() {
  saving.value = true;
  try {
    await auth.saveSettings(systemPrompt.value);
    ElMessage.success('保存成功');
  } catch (e) {
    ElMessage.error('保存失败');
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.settings-wrap { display: flex; justify-content: center; padding: 40px 16px; min-height: 100vh; background: #f5f7fa; }
.settings-card { background: #fff; border-radius: 8px; padding: 32px; width: 100%; max-width: 640px; box-shadow: 0 2px 8px rgba(0,0,0,.06); }
.title { margin: 0 0 24px; font-size: 18px; font-weight: 600; }
</style>
```

- [ ] **Step 4: router/index.js 加 /settings 路由**

在 `/kb/:id` 路由后追加：

```js
{ path: '/settings', name: 'settings', component: () => import('../views/SettingsView.vue') },
```

- [ ] **Step 5: ConversationList.vue 加设置链接**

在 `<script setup>` 的 import 中加 `Setting`：

```js
import { Delete, Edit, Collection, Setting } from '@element-plus/icons-vue';
```

在模板 `nav-footer` div 内的知识库链接后追加：

```html
<router-link to="/settings" class="kb-nav-link">
  <el-icon><Setting /></el-icon>
  设置
</router-link>
```

- [ ] **Step 6: 启动前端，手动验证**

```bash
cd intelligent-web-ui && npm run dev
```

访问 `http://localhost:5173`，登录后侧边栏底部出现"设置"链接，点击跳转 `/settings`，可输入 system prompt 并保存，刷新后值仍存在。

- [ ] **Step 7: Commit**

```bash
git add intelligent-web-ui/src/api/user.js \
        intelligent-web-ui/src/views/SettingsView.vue \
        intelligent-web-ui/src/stores/auth.js \
        intelligent-web-ui/src/router/index.js \
        intelligent-web-ui/src/components/ConversationList.vue
git commit -m "feat: settings page for global system prompt configuration"
```

---

### Task 8: 前端引用溯源渲染

**Files:**
- Modify: `intelligent-web-ui/src/stores/conversation.js`
- Modify: `intelligent-web-ui/src/views/ChatView.vue`
- Modify: `intelligent-web-ui/src/components/MessageList.vue`

- [ ] **Step 1: conversation.js — replaceLastAssistantId 支持 sources**

将 `replaceLastAssistantId` 方法改为接收第二个参数：

```js
replaceLastAssistantId(realId, sources) {
  const last = this.messages[this.messages.length - 1];
  if (last && last.role === 'assistant' && String(last.id).startsWith('tmp-')) {
    last.id = String(realId);
    if (sources) last.sources = sources;
  }
},
```

- [ ] **Step 2: ChatView.vue — onDone 传递 sources**

将 `onDone` 回调改为：

```js
onDone: (data) => {
  currentStream = null;
  if (data?.messageId) store.replaceLastAssistantId(data.messageId, data.sources ?? null);
  store.finishStreaming();
},
```

（`onError` 无需改动，错误消息不带 sources。）

- [ ] **Step 3: MessageList.vue — 脚注渲染**

在 assistant 消息的反馈按钮区域之前，添加来源折叠块。找到 assistant 消息的容器，在内容 `<div>` 下方追加：

```html
<el-collapse v-if="m.sources && m.sources.length" class="sources-collapse">
  <el-collapse-item title="参考来源" name="sources">
    <div v-for="s in m.sources" :key="s.index" class="source-item">
      <span class="source-index">[{{ s.index }}]</span>
      <span class="source-filename">{{ s.filename }}</span>
      <span class="source-excerpt">{{ s.excerpt }}</span>
    </div>
  </el-collapse-item>
</el-collapse>
```

在 `<style scoped>` 中追加：

```css
.sources-collapse { margin-top: 8px; font-size: 12px; }
.source-item { display: flex; gap: 6px; padding: 4px 0; border-bottom: 1px solid #f0f0f0; line-height: 1.4; }
.source-index { color: #409eff; flex-shrink: 0; font-weight: 600; }
.source-filename { color: #666; flex-shrink: 0; }
.source-excerpt { color: #999; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
```

- [ ] **Step 4: 验证历史消息的 sources 也能展示**

当 RAG 消息从 DB 读取时，`MessageVO.getSources()` 自动解析 `sources_json`，通过 `listByConversationWithFeedback` 查询返回。前端加载历史消息时，`m.sources` 已有值，脚注会自动渲染。无需额外改动。

- [ ] **Step 5: Commit**

```bash
git add intelligent-web-ui/src/stores/conversation.js \
        intelligent-web-ui/src/views/ChatView.vue \
        intelligent-web-ui/src/components/MessageList.vue
git commit -m "feat: render citation footnotes for RAG messages"
```

---

### Task 9: 冒烟测试

- [ ] **Step 1: 重启后端（确保新代码加载）**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests
# 停止旧进程后启动
mvn -f intelligent-server/pom.xml spring-boot:run > /tmp/server.log 2>&1 &
```

等待约 10 秒，确认启动：

```bash
curl -s http://localhost:8080/api/models | python3 -c "import sys,json; d=json.load(sys.stdin); print(d['code'])"
```

Expected: `0`

- [ ] **Step 2: 测试 System Prompt 设置**

```bash
# 登录
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"smoketest","password":"YOUR_PASSWORD"}' \
  | python3 -c "import sys,json; print(json.load(sys.stdin)['data'])")

# 设置 system prompt
curl -s -X PUT http://localhost:8080/api/user/settings \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"systemPrompt":"你是一名简洁的助手，每次回答不超过50字。"}'

# 验证 GET
curl -s http://localhost:8080/api/user/settings \
  -H "Authorization: Bearer $TOKEN"
```

Expected: `{"code":0,...,"data":{"systemPrompt":"你是一名简洁的助手，每次回答不超过50字。"}}`

- [ ] **Step 3: 前端验证设置持久化**

在浏览器访问 `http://localhost:5173/settings`，确认：
- 页面加载后 textarea 显示刚设置的 system prompt
- 修改后保存，刷新页面值仍存在

- [ ] **Step 4: 验证 RAG 引用溯源（需要已有知识库）**

如果有知识库，发一条与知识库内容相关的消息。检查：
- 回答中出现 `[1]`、`[2]` 标注
- 消息下方出现"参考来源"折叠块
- DB 中 `t_message.sources_json` 有值

```bash
mysql -h 127.0.0.1 -P 13306 -u root -proot123 intelligent \
  -e "SELECT id, role, LEFT(sources_json, 100) FROM t_message WHERE sources_json IS NOT NULL LIMIT 5;"
```

- [ ] **Step 5: 验证无 KB 时 sources 为空**

发送不带 kbId 的普通消息，检查 `done` 事件不含 `sources` 字段，`t_message.sources_json` 为 NULL。
