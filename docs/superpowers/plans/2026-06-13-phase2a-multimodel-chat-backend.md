# 阶段 2a：多模型对话后端 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 后端实现多模型可切换的流式对话：配置驱动的 Provider 注册表 + ModelRouter，SSE 流式问答，会话与消息管理，基于 Spring AI 官方 JdbcChatMemoryRepository 的多轮记忆。后端可独立运行、接口可调通、测试全绿（不依赖真实大模型 API）。

**Architecture:** 新增 `intelligent-ai-core` 模块承载 AI 能力（Provider 注册表、ModelRouter、ChatService 流式编排），依赖 `intelligent-domain`。`intelligent-server` 新增 ChatController（SSE）、ConversationController、ModelController。记忆采用双存储：Spring AI `JdbcChatMemoryRepository`（自动建 `SPRING_AI_CHAT_MEMORY` 表）管滚动窗口，`t_message` 表由 ChatService 写全量业务记录。

**Tech Stack:** Spring AI 1.1.x（BOM）、spring-ai-openai（OpenAI 兼容多 Provider，不走单实例自动装配）、spring-ai-starter-model-chat-memory-repository-jdbc、Reactor Flux（SSE）、已有 Java 17 / Spring Boot 3.5.5 / MyBatis / MySQL / Testcontainers 栈。

**关键设计决策（已与用户确认）：**
1. **本计划只做后端（2a）**。Vue 前端聊天界面是单独的计划 2b，待 2a 验收后基于真实接口编写。
2. **Provider 范围：OpenAI 兼容**（GLM `glm-5.1`、MiniMax `minimax-3`、DeepSeek 等）。全部经 `OpenAiApi` + `OpenAiChatModel` 按 baseUrl/apiKey 区分。注册表设计为可插拔，DashScope（spring-ai-alibaba）/ Ollama 作为后续增量接入（DashScope embedding 在阶段 3 RAG 引入）。
3. **记忆双存储**：用框架 `JdbcChatMemoryRepository`，不自定义 Repository（理由见 spec 5.1）。

**前置条件：** 阶段 1 已合入 main（common/domain/server 三模块、JWT 鉴权、Testcontainers 跑通）。本机构建须 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`；Docker(OrbStack) 运行供 Testcontainers（已配 `~/.docker-java.properties` api.version=1.41）。

**对应 spec：** `docs/superpowers/specs/2026-06-12-spring-ai-qa-system-design.md` 第 4 节、5.1 节、第 10 节阶段 2（后端部分）、第 6/7 节相关表与接口。

**重要 API 说明（基于 Spring AI 1.1.x 文档核实）：**
- 多 Provider 构造：`OpenAiApi.builder().baseUrl(url).apiKey(key).build()` → `OpenAiChatModel.builder().openAiApi(api).defaultOptions(OpenAiChatOptions.builder().model(name).build()).build()`。
- ChatClient：`ChatClient.builder(chatModel).defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build()).build()`。
- 流式：`chatClient.prompt().user(text).advisors(a -> a.param(ChatMemory.CONVERSATION_ID, id)).stream().chatResponse()` 返回 `Flux<ChatResponse>`。
- 用量：`chatResponse.getMetadata().getUsage().getPromptTokens()/.getCompletionTokens()`。
- 记忆：starter 自动装配 `ChatMemoryRepository`(Jdbc) 与 `ChatMemory`(MessageWindowChatMemory, 默认窗口 20)；`ChatMemory.CONVERSATION_ID` 必须每次调用经 `.advisors(a->a.param(...))` 传入。
- 注意：Spring AI 各类构造器/方法签名随版本微调。凡涉及 Spring AI 具体 API 的步骤，若编译报错，以本机 `~/.m2` 中实际 jar 的签名为准调整（**只调实现/测试辅助，不改测试断言语义**），并在报告中说明。

---

## 文件结构总览

```
spring-ai-intelligent/
├── pom.xml                                   # 加 spring-ai-bom、新模块 intelligent-ai-core
├── docker/mysql/init/02-chat-schema.sql      # t_conversation + t_message DDL
├── http/chat.http                            # 手动验证请求集
├── intelligent-domain/
│   └── src/main/java/com/intelligent/domain/
│       ├── entity/Conversation.java
│       ├── entity/Message.java
│       ├── mapper/ConversationMapper.java
│       ├── mapper/MessageMapper.java
│       └── dto/chat/{ChatRequest, ConversationVO, MessageVO, CreateConversationRequest, RenameConversationRequest}.java
├── intelligent-ai-core/
│   ├── pom.xml
│   └── src/main/java/com/intelligent/ai/
│       ├── model/ModelProviderProperties.java   # @ConfigurationProperties app.ai.providers
│       ├── model/ModelProviderRegistry.java      # 构建 Map<modelKey, ChatClient>
│       ├── model/ModelRouter.java                # provider+model -> ChatClient
│       ├── model/ModelInfo.java                  # /api/models 返回项 (record)
│       └── chat/ChatService.java                 # 流式编排 + 落库 t_message
└── intelligent-server/
    ├── src/main/java/com/intelligent/server/
    │   ├── controller/ModelController.java
    │   ├── controller/ConversationController.java
    │   ├── controller/ChatController.java         # SSE
    │   └── service/ConversationService.java
    ├── src/main/resources/application.yml         # 加 app.ai.providers + jdbc chat memory
    └── src/test/...                               # 各测试 + 测试 schema 追加
```

---

### Task 1: intelligent-ai-core 模块 + Spring AI 依赖装配

**Files:**
- Modify: `pom.xml`（父，加 spring-ai-bom、ai-core 模块声明与依赖管理）
- Create: `intelligent-ai-core/pom.xml`
- Modify: `intelligent-server/pom.xml`（加 ai-core + chat-memory-jdbc starter 依赖）
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/SpringAiProbe.java`（临时探针，验证后删除）

- [ ] **Step 1: 父 POM 加 Spring AI BOM 与版本属性**

在 `pom.xml` 的 `<properties>` 增加：

```xml
<spring-ai.version>1.1.2</spring-ai.version>
```

在 `<dependencyManagement><dependencies>` 增加（放在 spring-boot BOM 之后）：

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-bom</artifactId>
    <version>${spring-ai.version}</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
<dependency>
    <groupId>com.intelligent</groupId>
    <artifactId>intelligent-ai-core</artifactId>
    <version>${project.version}</version>
</dependency>
```

在 `<modules>` 增加（domain 之后、server 之前）：

```xml
<module>intelligent-ai-core</module>
```

注：若 `1.1.2` 在 Maven Central 解析失败，到 https://central.sonatype.com 查 `spring-ai-bom` 1.1.x 最新 patch 版替换，并在报告中说明。

- [ ] **Step 2: 创建 ai-core 模块 POM**

`intelligent-ai-core/pom.xml`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.intelligent</groupId>
        <artifactId>spring-ai-intelligent</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>

    <artifactId>intelligent-ai-core</artifactId>

    <dependencies>
        <dependency>
            <groupId>com.intelligent</groupId>
            <artifactId>intelligent-domain</artifactId>
        </dependency>
        <!-- OpenAI 兼容模型类（不引 starter，避免单实例自动装配） -->
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-openai</artifactId>
        </dependency>
        <!-- ChatClient / Advisor / ChatMemory 核心 -->
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-client-chat</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-configuration-processor</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <scope>provided</scope>
        </dependency>

        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

注：`spring-ai-openai` 与 `spring-ai-client-chat` 是否为正确 artifactId 以 BOM 为准——若其一不存在，用 `mvn dependency:tree` 或查 BOM 的 `spring-ai-bom` POM 确认真实坐标（1.1.x 中 ChatClient/Advisor 可能在 `spring-ai-client-chat`，ChatMemory 在 `spring-ai-model`/`spring-ai-core`）。探针类（Step 3）会暴露缺失的类。

- [ ] **Step 3: 写探针类验证关键类可导入**

`intelligent-ai-core/src/main/java/com/intelligent/ai/SpringAiProbe.java`：

```java
package com.intelligent.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import reactor.core.publisher.Flux;

/** 临时探针：仅用于验证 Spring AI 关键类在编译期可解析，Task 1 结束前删除。 */
class SpringAiProbe {
    void probe() {
        OpenAiApi api = OpenAiApi.builder().baseUrl("x").apiKey("y").build();
        OpenAiChatModel model = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model("m").build())
                .build();
        ChatClient client = ChatClient.builder(model).build();
        String cid = ChatMemory.CONVERSATION_ID;
        Class<?> advisor = MessageChatMemoryAdvisor.class;
        Class<?> resp = ChatResponse.class;
        Flux<ChatResponse> f = Flux.empty();
    }
}
```

- [ ] **Step 4: server 模块加依赖**

`intelligent-server/pom.xml` `<dependencies>` 增加（在 intelligent-domain 之后）：

```xml
<dependency>
    <groupId>com.intelligent</groupId>
    <artifactId>intelligent-ai-core</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-chat-memory-repository-jdbc</artifactId>
</dependency>
```

- [ ] **Step 5: 编译验证**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q clean compile`
Expected: BUILD SUCCESS。探针类编译通过即证明 Spring AI 关键类坐标正确。若某 import 不解析，按 Step 2 注释定位真实 artifactId 调整后重试，并在报告中记录最终坐标。

- [ ] **Step 6: 删除探针类**

```bash
rm intelligent-ai-core/src/main/java/com/intelligent/ai/SpringAiProbe.java
export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q clean compile
```
Expected: BUILD SUCCESS（无探针）。

- [ ] **Step 7: Commit**

```bash
git add pom.xml intelligent-ai-core intelligent-server/pom.xml
git commit -m "feat: 引入 intelligent-ai-core 模块与 Spring AI 依赖

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 2: 会话/消息实体、DTO 与 DDL

**Files:**
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/entity/Conversation.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/entity/Message.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/ChatRequest.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/ConversationVO.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/MessageVO.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/CreateConversationRequest.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/dto/chat/RenameConversationRequest.java`
- Create: `docker/mysql/init/02-chat-schema.sql`
- Modify: `intelligent-server/src/test/resources/sql/schema.sql`（追加两表，保持与 docker init 同步）

- [ ] **Step 1: 创建实体**

`Conversation.java`：

```java
package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Conversation {

    private Long id;
    private Long userId;
    private String title;
    private String modelProvider;
    private String modelName;
    private Boolean deleted;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
```

`Message.java`：

```java
package com.intelligent.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class Message {

    private Long id;
    private Long conversationId;
    private String role;          // user / assistant / system
    private String content;
    private String mediaUrl;
    private String tokenUsage;    // JSON 字符串：{"prompt":..,"completion":..}
    private Boolean interrupted;
    private LocalDateTime createdTime;
}
```

- [ ] **Step 2: 创建 DTO**

`ChatRequest.java`（SSE 问答请求体；阶段 2a 只用到 conversationId/content/provider/model，其余字段为后续阶段预留但本阶段先不加，遵循 YAGNI）：

```java
package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChatRequest {

    @NotNull(message = "会话 ID 不能为空")
    private Long conversationId;

    @NotBlank(message = "消息内容不能为空")
    private String content;

    @NotBlank(message = "provider 不能为空")
    private String provider;

    @NotBlank(message = "model 不能为空")
    private String model;
}
```

`CreateConversationRequest.java`：

```java
package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateConversationRequest {

    private String title;          // 可空，默认"新会话"

    @NotBlank(message = "provider 不能为空")
    private String provider;

    @NotBlank(message = "model 不能为空")
    private String model;
}
```

`RenameConversationRequest.java`：

```java
package com.intelligent.domain.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RenameConversationRequest {

    @NotBlank(message = "标题不能为空")
    @Size(max = 100, message = "标题最长 100 字符")
    private String title;
}
```

`ConversationVO.java`：

```java
package com.intelligent.domain.dto.chat;

import com.intelligent.domain.entity.Conversation;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ConversationVO {

    private Long id;
    private String title;
    private String modelProvider;
    private String modelName;
    private LocalDateTime updatedTime;

    public static ConversationVO from(Conversation c) {
        ConversationVO vo = new ConversationVO();
        vo.setId(c.getId());
        vo.setTitle(c.getTitle());
        vo.setModelProvider(c.getModelProvider());
        vo.setModelName(c.getModelName());
        vo.setUpdatedTime(c.getUpdatedTime());
        return vo;
    }
}
```

`MessageVO.java`：

```java
package com.intelligent.domain.dto.chat;

import com.intelligent.domain.entity.Message;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MessageVO {

    private Long id;
    private String role;
    private String content;
    private String mediaUrl;
    private Boolean interrupted;
    private LocalDateTime createdTime;

    public static MessageVO from(Message m) {
        MessageVO vo = new MessageVO();
        vo.setId(m.getId());
        vo.setRole(m.getRole());
        vo.setContent(m.getContent());
        vo.setMediaUrl(m.getMediaUrl());
        vo.setInterrupted(m.getInterrupted());
        vo.setCreatedTime(m.getCreatedTime());
        return vo;
    }
}
```

- [ ] **Step 3: 创建 DDL**

`docker/mysql/init/02-chat-schema.sql`：

```sql
CREATE TABLE IF NOT EXISTS t_conversation (
    id             BIGINT       NOT NULL PRIMARY KEY,
    user_id        BIGINT       NOT NULL,
    title          VARCHAR(100) NOT NULL DEFAULT '新会话',
    model_provider VARCHAR(32)  NOT NULL,
    model_name     VARCHAR(64)  NOT NULL,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    created_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_user (user_id, deleted)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '会话表';

CREATE TABLE IF NOT EXISTS t_message (
    id              BIGINT      NOT NULL PRIMARY KEY,
    conversation_id BIGINT      NOT NULL,
    role            VARCHAR(16) NOT NULL,
    content         MEDIUMTEXT  NOT NULL,
    media_url       VARCHAR(512) NULL,
    token_usage     VARCHAR(128) NULL,
    interrupted     TINYINT     NOT NULL DEFAULT 0,
    created_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_conversation (conversation_id, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT '消息表';
```

- [ ] **Step 4: 测试 schema 追加同样两表**

把上面 Step 3 的两条 `CREATE TABLE` 原样追加到 `intelligent-server/src/test/resources/sql/schema.sql` 末尾（该文件已含 t_user）。保持与 docker init 内容一致。

- [ ] **Step 5: 编译验证**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-domain -am compile`
Expected: BUILD SUCCESS。

- [ ] **Step 6: Commit**

```bash
git add intelligent-domain docker/mysql/init/02-chat-schema.sql intelligent-server/src/test/resources/sql/schema.sql
git commit -m "feat: 会话与消息实体、DTO 及 DDL

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 3: ConversationMapper 与 MessageMapper（TDD，Testcontainers）

**Files:**
- Test: `intelligent-server/src/test/java/com/intelligent/server/mapper/ConversationMapperTest.java`
- Test: `intelligent-server/src/test/java/com/intelligent/server/mapper/MessageMapperTest.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/mapper/ConversationMapper.java`
- Create: `intelligent-domain/src/main/java/com/intelligent/domain/mapper/MessageMapper.java`

- [ ] **Step 1: 写失败测试 ConversationMapperTest**

`ConversationMapperTest.java`：

```java
package com.intelligent.server.mapper;

import com.intelligent.domain.entity.Conversation;
import com.intelligent.domain.mapper.ConversationMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class ConversationMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    ConversationMapper conversationMapper;

    private Conversation newConversation(long id, long userId, String title) {
        Conversation c = new Conversation();
        c.setId(id);
        c.setUserId(userId);
        c.setTitle(title);
        c.setModelProvider("glm");
        c.setModelName("glm-5.1");
        c.setDeleted(false);
        return c;
    }

    @Test
    void insertAndSelectById() {
        conversationMapper.insert(newConversation(1L, 100L, "会话A"));
        Conversation found = conversationMapper.selectById(1L);
        assertThat(found).isNotNull();
        assertThat(found.getUserId()).isEqualTo(100L);
        assertThat(found.getTitle()).isEqualTo("会话A");
        assertThat(found.getDeleted()).isFalse();
        assertThat(found.getCreatedTime()).isNotNull();
    }

    @Test
    void listByUserExcludesDeletedAndOtherUsers() {
        conversationMapper.insert(newConversation(10L, 200L, "保留"));
        conversationMapper.insert(newConversation(11L, 200L, "已删"));
        conversationMapper.insert(newConversation(12L, 999L, "他人"));
        conversationMapper.softDelete(11L, 200L);

        List<Conversation> list = conversationMapper.listByUser(200L);
        assertThat(list).extracting(Conversation::getId).containsExactly(10L);
    }

    @Test
    void renameOnlyAffectsOwner() {
        conversationMapper.insert(newConversation(20L, 300L, "旧标题"));
        int updated = conversationMapper.rename(20L, 300L, "新标题");
        assertThat(updated).isEqualTo(1);
        assertThat(conversationMapper.selectById(20L).getTitle()).isEqualTo("新标题");

        int wrongOwner = conversationMapper.rename(20L, 301L, "黑客改名");
        assertThat(wrongOwner).isEqualTo(0);
    }

    @Test
    void softDeleteOnlyAffectsOwner() {
        conversationMapper.insert(newConversation(30L, 400L, "会话"));
        assertThat(conversationMapper.softDelete(30L, 401L)).isEqualTo(0);
        assertThat(conversationMapper.softDelete(30L, 400L)).isEqualTo(1);
        assertThat(conversationMapper.listByUser(400L)).isEmpty();
    }
}
```

- [ ] **Step 2: 写失败测试 MessageMapperTest**

`MessageMapperTest.java`：

```java
package com.intelligent.server.mapper;

import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class MessageMapperTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    MessageMapper messageMapper;

    private Message msg(long id, long convId, String role, String content) {
        Message m = new Message();
        m.setId(id);
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setInterrupted(false);
        return m;
    }

    @Test
    void insertAndListByConversationOrdered() {
        messageMapper.insert(msg(1L, 50L, "user", "你好"));
        messageMapper.insert(msg(2L, 50L, "assistant", "你好，有什么可以帮你"));
        messageMapper.insert(msg(3L, 51L, "user", "其他会话"));

        List<Message> list = messageMapper.listByConversation(50L);
        assertThat(list).extracting(Message::getId).containsExactly(1L, 2L);
        assertThat(list.get(0).getContent()).isEqualTo("你好");
        assertThat(list.get(0).getCreatedTime()).isNotNull();
    }

    @Test
    void insertWithUsageAndInterrupted() {
        Message m = msg(10L, 60L, "assistant", "半截回答");
        m.setTokenUsage("{\"prompt\":12,\"completion\":34}");
        m.setInterrupted(true);
        messageMapper.insert(m);

        Message found = messageMapper.listByConversation(60L).get(0);
        assertThat(found.getTokenUsage()).contains("\"prompt\":12");
        assertThat(found.getInterrupted()).isTrue();
    }
}
```

- [ ] **Step 3: 运行确认编译失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest='ConversationMapperTest,MessageMapperTest'`
Expected: COMPILATION ERROR（Mapper 不存在）。

- [ ] **Step 4: 实现 ConversationMapper**

`intelligent-domain/src/main/java/com/intelligent/domain/mapper/ConversationMapper.java`：

```java
package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.Conversation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ConversationMapper {

    @Insert("INSERT INTO t_conversation(id, user_id, title, model_provider, model_name, deleted) " +
            "VALUES(#{id}, #{userId}, #{title}, #{modelProvider}, #{modelName}, #{deleted})")
    int insert(Conversation conversation);

    @Select("SELECT * FROM t_conversation WHERE id = #{id}")
    Conversation selectById(Long id);

    @Select("SELECT * FROM t_conversation WHERE user_id = #{userId} AND deleted = 0 " +
            "ORDER BY updated_time DESC")
    List<Conversation> listByUser(Long userId);

    @Update("UPDATE t_conversation SET title = #{title} WHERE id = #{id} AND user_id = #{userId} AND deleted = 0")
    int rename(Long id, Long userId, String title);

    @Update("UPDATE t_conversation SET deleted = 1 WHERE id = #{id} AND user_id = #{userId} AND deleted = 0")
    int softDelete(Long id, Long userId);
}
```

- [ ] **Step 5: 实现 MessageMapper**

`intelligent-domain/src/main/java/com/intelligent/domain/mapper/MessageMapper.java`：

```java
package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.Message;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MessageMapper {

    @Insert("INSERT INTO t_message(id, conversation_id, role, content, media_url, token_usage, interrupted) " +
            "VALUES(#{id}, #{conversationId}, #{role}, #{content}, #{mediaUrl}, #{tokenUsage}, #{interrupted})")
    int insert(Message message);

    @Select("SELECT * FROM t_message WHERE conversation_id = #{conversationId} ORDER BY id ASC")
    List<Message> listByConversation(Long conversationId);
}
```

- [ ] **Step 6: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest='ConversationMapperTest,MessageMapperTest'`
Expected: ConversationMapperTest 4 + MessageMapperTest 2 = Tests run: 6, Failures: 0。

- [ ] **Step 7: Commit**

```bash
git add intelligent-domain intelligent-server
git commit -m "feat: 会话与消息 Mapper 及集成测试

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 4: Provider 配置、注册表与 ModelRouter（TDD 单元）

**Files:**
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/model/ModelProviderProperties.java`
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/model/ModelInfo.java`
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/model/ModelProviderRegistry.java`
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/model/ModelRouter.java`
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/model/ModelRouterTest.java`
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/model/ModelProviderRegistryTest.java`

设计：`ModelProviderProperties` 绑定 `app.ai.providers`（列表，每项含 name/base-url/api-key/models）。`ModelProviderRegistry` 在构造时遍历配置，为每个 provider 的每个 model 构建一个 `ChatClient`（带 `MessageChatMemoryAdvisor`），存入 `Map<String, ChatClient>`，key 为 `provider:model`；同时构建 `List<ModelInfo>` 供 `/api/models`。`ModelRouter` 持有 registry，按 `provider+model` 取 ChatClient，找不到抛 `BizException(ErrorCode.BAD_REQUEST, ...)`。

记忆 advisor 依赖 `ChatMemory` bean（由 jdbc starter 自动装配，仅存在于 server 运行时上下文）。为使 ai-core 单测不依赖 Spring 上下文，`ModelProviderRegistry` 构造函数接收 `ChatMemory` 作为参数（由调用方注入）。

- [ ] **Step 1: 写失败测试 ModelProviderRegistryTest**

`ModelProviderRegistryTest.java`（验证按配置构建出正确数量的 ChatClient 与 ModelInfo，不发起真实调用）：

```java
package com.intelligent.ai.model;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModelProviderRegistryTest {

    private ModelProviderProperties props() {
        ModelProviderProperties p = new ModelProviderProperties();
        ModelProviderProperties.Provider glm = new ModelProviderProperties.Provider();
        glm.setName("glm");
        glm.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
        glm.setApiKey("test-key");
        ModelProviderProperties.ModelEntry glm51 = new ModelProviderProperties.ModelEntry();
        glm51.setName("glm-5.1");
        glm51.setVision(true);
        glm51.setTools(true);
        glm.setModels(List.of(glm51));

        ModelProviderProperties.Provider minimax = new ModelProviderProperties.Provider();
        minimax.setName("minimax");
        minimax.setBaseUrl("https://api.minimaxi.com/v1");
        minimax.setApiKey("test-key-2");
        ModelProviderProperties.ModelEntry mm = new ModelProviderProperties.ModelEntry();
        mm.setName("minimax-3");
        minimax.setModels(List.of(mm));

        p.setProviders(List.of(glm, minimax));
        return p;
    }

    private ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder().build();
    }

    @Test
    void buildsOneClientPerProviderModel() {
        ModelProviderRegistry registry = new ModelProviderRegistry(props(), chatMemory());
        assertThat(registry.getClient("glm", "glm-5.1")).isNotNull();
        assertThat(registry.getClient("minimax", "minimax-3")).isNotNull();
        assertThat(registry.getClient("glm", "not-exist")).isNull();
    }

    @Test
    void exposesModelInfoWithCapabilities() {
        ModelProviderRegistry registry = new ModelProviderRegistry(props(), chatMemory());
        List<ModelInfo> infos = registry.listModels();
        assertThat(infos).hasSize(2);
        ModelInfo glm = infos.stream().filter(i -> i.model().equals("glm-5.1")).findFirst().orElseThrow();
        assertThat(glm.provider()).isEqualTo("glm");
        assertThat(glm.vision()).isTrue();
        assertThat(glm.tools()).isTrue();
        ModelInfo mm = infos.stream().filter(i -> i.model().equals("minimax-3")).findFirst().orElseThrow();
        assertThat(mm.vision()).isFalse();
    }
}
```

- [ ] **Step 2: 写失败测试 ModelRouterTest**

`ModelRouterTest.java`：

```java
package com.intelligent.ai.model;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRouterTest {

    private ModelRouter router() {
        ModelProviderProperties p = new ModelProviderProperties();
        ModelProviderProperties.Provider glm = new ModelProviderProperties.Provider();
        glm.setName("glm");
        glm.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
        glm.setApiKey("k");
        ModelProviderProperties.ModelEntry e = new ModelProviderProperties.ModelEntry();
        e.setName("glm-5.1");
        glm.setModels(List.of(e));
        p.setProviders(List.of(glm));
        ModelProviderRegistry registry = new ModelProviderRegistry(p, MessageWindowChatMemory.builder().build());
        return new ModelRouter(registry);
    }

    @Test
    void routesToConfiguredModel() {
        ChatClient client = router().route("glm", "glm-5.1");
        assertThat(client).isNotNull();
    }

    @Test
    void unknownModelThrowsBadRequest() {
        assertThatThrownBy(() -> router().route("glm", "ghost-model"))
                .isInstanceOf(BizException.class)
                .hasFieldOrPropertyWithValue("code", ErrorCode.BAD_REQUEST.getCode());
    }
}
```

- [ ] **Step 3: 运行确认编译失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test`
Expected: COMPILATION ERROR（类不存在）。

- [ ] **Step 4: 实现 ModelProviderProperties**

```java
package com.intelligent.ai.model;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "app.ai")
public class ModelProviderProperties {

    private List<Provider> providers = new ArrayList<>();

    @Data
    public static class Provider {
        private String name;
        private String baseUrl;
        private String apiKey;
        private List<ModelEntry> models = new ArrayList<>();
    }

    @Data
    public static class ModelEntry {
        private String name;
        private boolean vision = false;
        private boolean tools = false;
    }
}
```

- [ ] **Step 5: 实现 ModelInfo**

```java
package com.intelligent.ai.model;

public record ModelInfo(String provider, String model, boolean vision, boolean tools) {
}
```

- [ ] **Step 6: 实现 ModelProviderRegistry**

```java
package com.intelligent.ai.model;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按配置为每个 provider:model 构建一个带记忆 advisor 的 ChatClient。
 * 仅支持 OpenAI 兼容 provider；后续接入 DashScope/Ollama 时在此扩展构建分支。
 */
public class ModelProviderRegistry {

    private final Map<String, ChatClient> clients = new LinkedHashMap<>();
    private final List<ModelInfo> models = new ArrayList<>();

    public ModelProviderRegistry(ModelProviderProperties properties, ChatMemory chatMemory) {
        for (ModelProviderProperties.Provider provider : properties.getProviders()) {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(provider.getBaseUrl())
                    .apiKey(provider.getApiKey())
                    .build();
            for (ModelProviderProperties.ModelEntry entry : provider.getModels()) {
                OpenAiChatModel chatModel = OpenAiChatModel.builder()
                        .openAiApi(api)
                        .defaultOptions(OpenAiChatOptions.builder().model(entry.getName()).build())
                        .build();
                ChatClient client = ChatClient.builder(chatModel)
                        .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                        .build();
                clients.put(key(provider.getName(), entry.getName()), client);
                models.add(new ModelInfo(provider.getName(), entry.getName(),
                        entry.isVision(), entry.isTools()));
            }
        }
    }

    public ChatClient getClient(String provider, String model) {
        return clients.get(key(provider, model));
    }

    public List<ModelInfo> listModels() {
        return List.copyOf(models);
    }

    private static String key(String provider, String model) {
        return provider + ":" + model;
    }
}
```

- [ ] **Step 7: 实现 ModelRouter**

```java
package com.intelligent.ai.model;

import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import org.springframework.ai.chat.client.ChatClient;

public class ModelRouter {

    private final ModelProviderRegistry registry;

    public ModelRouter(ModelProviderRegistry registry) {
        this.registry = registry;
    }

    public ChatClient route(String provider, String model) {
        ChatClient client = registry.getClient(provider, model);
        if (client == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的模型：" + provider + "/" + model);
        }
        return client;
    }

    public java.util.List<ModelInfo> listModels() {
        return registry.listModels();
    }
}
```

注：ai-core 的 pom 需能访问 `com.intelligent.common`（BizException/ErrorCode）。它经 `intelligent-domain` 传递依赖 common（domain 依赖 common）。确认编译可解析 common 类；若不可，在 ai-core pom 显式加 intelligent-common 依赖。

- [ ] **Step 8: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test`
Expected: ModelProviderRegistryTest 2 + ModelRouterTest 2 = Tests run: 4, Failures: 0。

- [ ] **Step 9: Commit**

```bash
git add intelligent-ai-core
git commit -m "feat: Provider 注册表与 ModelRouter

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 5: ChatService 流式编排（TDD，Mock ChatModel）

**Files:**
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/ChatService.java`
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/chat/SseEvent.java`（SSE 事件载荷类型）
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/chat/ChatServiceTest.java`

设计：`ChatService.stream(provider, model, conversationId, content, userId)` 返回 `Flux<ServerSentEvent<String>>`。流程：
1. 先把 user 消息写入 t_message（messageMapper.insert）。
2. `router.route(provider,model).prompt().user(content).advisors(a->a.param(CONVERSATION_ID, convId)).stream().chatResponse()` 得到 `Flux<ChatResponse>`。
3. 每个增量 chunk → `message` 事件（取 `resp.getResult().getOutput().getText()` 增量文本）；累积全文与最后一次 usage。
4. 流正常结束（`doOnComplete`/`concatWith`）→ 写 assistant 消息（含 tokenUsage JSON）→ 发 `done` 事件（JSON：messageId + promptTokens + completionTokens）。
5. 流出错 → 写已累积的半截 assistant 消息并标记 interrupted=true → 发 `error` 事件（可读消息）正常结束。

`tool` 事件本阶段不产生（工具在阶段 4），但事件类型枚举预留。

为可测：ChatService 依赖 `ModelRouter` 与 `MessageMapper` 与一个 ID 生成器（用 `cn.hutool.core.util.IdUtil.getSnowflakeNextId()` 静态即可）。测试用 Mockito mock `ModelRouter.route(...)` 返回 `ChatClient.create(mockChatModel)`，mock `chatModel.stream(any())` 返回 canned `Flux<ChatResponse>`。

- [ ] **Step 1: 写 SseEvent 载荷类型**

`SseEvent.java`：

```java
package com.intelligent.ai.chat;

/** SSE 事件名常量。 */
public final class SseEvent {
    public static final String MESSAGE = "message";
    public static final String TOOL = "tool";
    public static final String ERROR = "error";
    public static final String DONE = "done";

    private SseEvent() {
    }
}
```

- [ ] **Step 2: 写失败测试 ChatServiceTest**

`ChatServiceTest.java`：

```java
package com.intelligent.ai.chat;

import com.intelligent.ai.model.ModelRouter;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    ModelRouter modelRouter;
    @Mock
    MessageMapper messageMapper;
    @Mock
    ChatModel chatModel;

    private ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Test
    void streamsMessageEventsThenDoneAndPersistsBothMessages() {
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("你好"), chunk("，世界")));
        when(modelRouter.route("glm", "glm-5.1")).thenReturn(ChatClient.create(chatModel));

        ChatService service = new ChatService(modelRouter, messageMapper);

        Flux<ServerSentEvent<String>> flux =
                service.stream("glm", "glm-5.1", 500L, "在吗", 100L);

        List<ServerSentEvent<String>> events = flux.collectList().block();
        assertThat(events).isNotNull();
        // 至少包含两个 message 事件 + 一个 done 事件
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "你好".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "，世界".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.DONE.equals(e.event()));

        // 落库：user 消息 + assistant 消息（完整拼接）各一次
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        List<Message> saved = captor.getAllValues();
        assertThat(saved).extracting(Message::getRole).containsExactly("user", "assistant");
        assertThat(saved.get(0).getContent()).isEqualTo("在吗");
        assertThat(saved.get(1).getContent()).isEqualTo("你好，世界");
        assertThat(saved.get(1).getInterrupted()).isFalse();
    }

    @Test
    void emitsErrorEventAndPersistsInterruptedOnStreamError() {
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(chunk("半截")).concatWith(Flux.error(new RuntimeException("上游超时"))));
        when(modelRouter.route("glm", "glm-5.1")).thenReturn(ChatClient.create(chatModel));

        ChatService service = new ChatService(modelRouter, messageMapper);

        Flux<ServerSentEvent<String>> flux =
                service.stream("glm", "glm-5.1", 501L, "问题", 100L);

        List<ServerSentEvent<String>> events = flux.collectList().block();
        assertThat(events).isNotNull();
        assertThat(events).anyMatch(e -> SseEvent.MESSAGE.equals(e.event()) && "半截".equals(e.data()));
        assertThat(events).anyMatch(e -> SseEvent.ERROR.equals(e.event()));

        // user + 半截 assistant（interrupted=true）
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        Message assistant = captor.getAllValues().get(1);
        assertThat(assistant.getRole()).isEqualTo("assistant");
        assertThat(assistant.getContent()).isEqualTo("半截");
        assertThat(assistant.getInterrupted()).isTrue();
    }
}
```

注：`ChatResponse`/`Generation`/`AssistantMessage` 构造器签名以本机 spring-ai jar 为准。若 `new ChatResponse(List<Generation>)` 或 `new Generation(AssistantMessage)` 签名不符（例如 Generation 需 `new Generation(new AssistantMessage(text))` 之外的参数），调整测试辅助 `chunk()` 方法的构造方式即可，**保持断言语义不变**（message 事件文本、done/error 事件、两次落库、interrupted 标记）。增量文本取值方法（`getOutput().getText()` 还是 `getText()`）同样以实际 API 为准，在 ChatService 实现里对齐。

- [ ] **Step 3: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=ChatServiceTest`
Expected: COMPILATION ERROR（ChatService 不存在）。

- [ ] **Step 4: 实现 ChatService**

`ChatService.java`（实现要点见下；增量文本取值、usage 取值以实际 API 对齐）：

```java
package com.intelligent.ai.chat;

import cn.hutool.core.util.IdUtil;
import com.intelligent.ai.model.ModelRouter;
import com.intelligent.domain.entity.Message;
import com.intelligent.domain.mapper.MessageMapper;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicReference;

@Service
public class ChatService {

    private final ModelRouter modelRouter;
    private final MessageMapper messageMapper;

    public ChatService(ModelRouter modelRouter, MessageMapper messageMapper) {
        this.modelRouter = modelRouter;
        this.messageMapper = messageMapper;
    }

    public Flux<ServerSentEvent<String>> stream(String provider, String model,
                                                Long conversationId, String content, Long userId) {
        // 1. 落库 user 消息
        insertMessage(conversationId, "user", content, null, false);

        StringBuilder full = new StringBuilder();
        long assistantId = IdUtil.getSnowflakeNextId();
        AtomicReference<ChatResponse> last = new AtomicReference<>();

        Flux<ServerSentEvent<String>> body = modelRouter.route(provider, model)
                .prompt()
                .user(content)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(conversationId)))
                .stream()
                .chatResponse()
                .mapNotNull(resp -> {
                    last.set(resp);
                    String delta = resp.getResult() != null && resp.getResult().getOutput() != null
                            ? resp.getResult().getOutput().getText() : null;
                    if (delta == null || delta.isEmpty()) {
                        return null;
                    }
                    full.append(delta);
                    return sse(SseEvent.MESSAGE, delta);
                });

        return body
                .concatWith(Flux.defer(() -> {
                    // 正常结束：落库 assistant 全文 + done
                    String usageJson = usageJson(last.get());
                    insertAssistant(assistantId, conversationId, full.toString(), usageJson, false);
                    return Flux.just(sse(SseEvent.DONE, doneJson(assistantId, last.get())));
                }))
                .onErrorResume(err -> {
                    // 异常：落库半截 assistant(interrupted) + error 事件
                    insertAssistant(assistantId, conversationId, full.toString(), null, true);
                    return Flux.just(sse(SseEvent.ERROR, readable(err)));
                });
    }

    private void insertMessage(Long convId, String role, String content, String usage, boolean interrupted) {
        Message m = new Message();
        m.setId(IdUtil.getSnowflakeNextId());
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        messageMapper.insert(m);
    }

    private void insertAssistant(long id, Long convId, String content, String usage, boolean interrupted) {
        Message m = new Message();
        m.setId(id);
        m.setConversationId(convId);
        m.setRole("assistant");
        m.setContent(content);
        m.setTokenUsage(usage);
        m.setInterrupted(interrupted);
        messageMapper.insert(m);
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    private static String usageJson(ChatResponse resp) {
        if (resp == null || resp.getMetadata() == null || resp.getMetadata().getUsage() == null) {
            return null;
        }
        var u = resp.getMetadata().getUsage();
        return "{\"prompt\":" + u.getPromptTokens() + ",\"completion\":" + u.getCompletionTokens() + "}";
    }

    private static String doneJson(long messageId, ChatResponse resp) {
        String usage = usageJson(resp);
        return "{\"messageId\":" + messageId + ",\"usage\":" + (usage == null ? "null" : usage) + "}";
    }

    private static String readable(Throwable err) {
        return "对话生成失败：" + (err.getMessage() == null ? err.getClass().getSimpleName() : err.getMessage());
    }
}
```

注：`resp.getResult().getOutput().getText()` 取增量文本的方法名以实际 API 为准（可能是 `getContent()`）。usage getter（`getPromptTokens`/`getCompletionTokens`）Task 1 探针已间接验证过 ChatResponse 可用，具体 getter 以 jar 为准。先让编译通过，再让测试通过。

- [ ] **Step 5: 加 reactor-test 依赖（如缺）**

测试用到 `reactor.test.StepVerifier`（实际本测试用的是 `collectList().block()`，可不必引入；若编译报 StepVerifier 缺失，删掉该 import——测试未真正使用它）。确认测试 import 中未使用的 `StepVerifier` 已移除。

- [ ] **Step 6: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=ChatServiceTest`
Expected: Tests run: 2, Failures: 0。

- [ ] **Step 7: Commit**

```bash
git add intelligent-ai-core
git commit -m "feat: ChatService 流式编排与消息落库

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 6: AI 自动装配（Registry/Router/ChatMemory bean）

**Files:**
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/config/AiCoreAutoConfiguration.java`
- Create: `intelligent-ai-core/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Create: `intelligent-ai-core/src/test/java/com/intelligent/ai/config/AiCoreAutoConfigurationTest.java`

设计：ai-core 提供自动配置，声明 `ModelProviderProperties`（@EnableConfigurationProperties）、`ModelProviderRegistry`（注入 ChatMemory）、`ModelRouter` 三个 bean。`ChatMemory`/`ChatMemoryRepository` 由 server 引入的 jdbc starter 自动装配，ai-core 只 `@Autowired` 使用。`ChatService` 已是 `@Service`，会被 server 的组件扫描（包根 com.intelligent）扫到——但 ai-core 的 config bean 不在 server 的扫描范围内吗？server 启动类在 `com.intelligent`，扫描 `com.intelligent.*` 覆盖 ai-core 的 `@Service`/`@Component`。为清晰与可测，仍用显式 AutoConfiguration 注册 registry/router（它们是 new 出来的普通类，非注解 bean）。

- [ ] **Step 1: 写自动配置类**

```java
package com.intelligent.ai.config;

import com.intelligent.ai.model.ModelProviderProperties;
import com.intelligent.ai.model.ModelProviderRegistry;
import com.intelligent.ai.model.ModelRouter;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(ModelProviderProperties.class)
public class AiCoreAutoConfiguration {

    @Bean
    public ModelProviderRegistry modelProviderRegistry(ModelProviderProperties properties, ChatMemory chatMemory) {
        return new ModelProviderRegistry(properties, chatMemory);
    }

    @Bean
    public ModelRouter modelRouter(ModelProviderRegistry registry) {
        return new ModelRouter(registry);
    }
}
```

- [ ] **Step 2: 注册自动配置**

`intelligent-ai-core/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`：

```
com.intelligent.ai.config.AiCoreAutoConfiguration
```

- [ ] **Step 3: 写测试（ApplicationContextRunner，验证 bean 装配，无真实 API）**

`AiCoreAutoConfigurationTest.java`：

```java
package com.intelligent.ai.config;

import com.intelligent.ai.model.ModelRouter;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class AiCoreAutoConfigurationTest {

    @Test
    void registersRouterWhenProvidersConfigured() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AiCoreAutoConfiguration.class))
                .withUserConfiguration(TestChatMemoryConfig.class)
                .withPropertyValues(
                        "app.ai.providers[0].name=glm",
                        "app.ai.providers[0].base-url=https://open.bigmodel.cn/api/paas/v4",
                        "app.ai.providers[0].api-key=test",
                        "app.ai.providers[0].models[0].name=glm-5.1",
                        "app.ai.providers[0].models[0].vision=true"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(ModelRouter.class);
                    ModelRouter router = context.getBean(ModelRouter.class);
                    assertThat(router.listModels()).hasSize(1);
                    assertThat(router.route("glm", "glm-5.1")).isNotNull();
                });
    }

    @Configuration
    static class TestChatMemoryConfig {
        @Bean
        ChatMemory chatMemory() {
            return MessageWindowChatMemory.builder().build();
        }
    }
}
```

- [ ] **Step 4: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=AiCoreAutoConfigurationTest`
Expected: Tests run: 1, Failures: 0。

- [ ] **Step 5: Commit**

```bash
git add intelligent-ai-core
git commit -m "feat: ai-core 自动配置 Registry/Router

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 7: ConversationService + ConversationController（TDD MockMvc）

**Files:**
- Create: `intelligent-server/src/main/java/com/intelligent/server/service/ConversationService.java`
- Create: `intelligent-server/src/main/java/com/intelligent/server/controller/ConversationController.java`
- Test: `intelligent-server/src/test/java/com/intelligent/server/controller/ConversationControllerTest.java`

设计：ConversationService 用 `UserContext.getUserId()` 强制按用户隔离。方法：`create(req)→ConversationVO`、`list()→List<ConversationVO>`、`rename(id, req)`、`delete(id)`(软删)、`messages(id)→List<MessageVO>`（先校验会话归属当前用户）。归属校验失败抛 `BizException(FORBIDDEN)` 或 `NOT_FOUND`。auto-title（首条消息后用模型生成标题）属增强项，本阶段创建时用请求 title 或默认"新会话"，自动标题留到 2b 或后续（避免本阶段引入额外模型调用）。

- [ ] **Step 1: 写失败测试 ConversationControllerTest**

`ConversationControllerTest.java`（完整上下文 + Testcontainers；复用阶段 1 的注册/登录拿 token，再操作会话）：

```java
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
        Number id = JsonPath.read(created, "$.data.id");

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
        Number id = JsonPath.read(created, "$.data.id");

        // 攻击者改名 / 查消息 应失败（非 code 0）
        mockMvc.perform(put("/api/conversations/" + id)
                        .header("Authorization", "Bearer " + attacker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"篡改\"}"))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));

        mockMvc.perform(get("/api/conversations/" + id + "/messages")
                        .header("Authorization", "Bearer " + attacker))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not(0)));
    }

    @Test
    @Order(3)
    void requiresAuth() throws Exception {
        mockMvc.perform(get("/api/conversations"))
                .andExpect(status().isUnauthorized());
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest=ConversationControllerTest`
Expected: 失败（接口 404）。

- [ ] **Step 3: 实现 ConversationService**

```java
package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.domain.dto.chat.ConversationVO;
import com.intelligent.domain.dto.chat.CreateConversationRequest;
import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.entity.Conversation;
import com.intelligent.domain.mapper.ConversationMapper;
import com.intelligent.domain.mapper.MessageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;

    public ConversationVO create(CreateConversationRequest req) {
        Conversation c = new Conversation();
        c.setId(IdUtil.getSnowflakeNextId());
        c.setUserId(UserContext.getUserId());
        c.setTitle(StrUtil.blankToDefault(req.getTitle(), "新会话"));
        c.setModelProvider(req.getProvider());
        c.setModelName(req.getModel());
        c.setDeleted(false);
        conversationMapper.insert(c);
        return ConversationVO.from(conversationMapper.selectById(c.getId()));
    }

    public List<ConversationVO> list() {
        return conversationMapper.listByUser(UserContext.getUserId()).stream()
                .map(ConversationVO::from)
                .toList();
    }

    public void rename(Long id, String title) {
        int updated = conversationMapper.rename(id, UserContext.getUserId(), title);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
    }

    public void delete(Long id) {
        int updated = conversationMapper.softDelete(id, UserContext.getUserId());
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
    }

    public List<MessageVO> messages(Long id) {
        verifyOwnership(id);
        return messageMapper.listByConversation(id).stream()
                .map(MessageVO::from)
                .toList();
    }

    /** 校验会话归属当前用户，供查消息/发消息复用。 */
    public Conversation verifyOwnership(Long conversationId) {
        Conversation c = conversationMapper.selectById(conversationId);
        if (c == null || Boolean.TRUE.equals(c.getDeleted())
                || !c.getUserId().equals(UserContext.getUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在或无权操作");
        }
        return c;
    }
}
```

- [ ] **Step 4: 实现 ConversationController**

```java
package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.chat.ConversationVO;
import com.intelligent.domain.dto.chat.CreateConversationRequest;
import com.intelligent.domain.dto.chat.MessageVO;
import com.intelligent.domain.dto.chat.RenameConversationRequest;
import com.intelligent.server.service.ConversationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;

    @PostMapping
    public Result<ConversationVO> create(@RequestBody @Valid CreateConversationRequest req) {
        return Result.ok(conversationService.create(req));
    }

    @GetMapping
    public Result<List<ConversationVO>> list() {
        return Result.ok(conversationService.list());
    }

    @PutMapping("/{id}")
    public Result<Void> rename(@PathVariable Long id, @RequestBody @Valid RenameConversationRequest req) {
        conversationService.rename(id, req.getTitle());
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        conversationService.delete(id);
        return Result.ok();
    }

    @GetMapping("/{id}/messages")
    public Result<List<MessageVO>> messages(@PathVariable Long id) {
        return Result.ok(conversationService.messages(id));
    }
}
```

- [ ] **Step 5: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest=ConversationControllerTest`
Expected: Tests run: 3, Failures: 0。

注：本测试启动完整上下文，会触发 ai-core 自动配置与 jdbc chat memory starter。需要 `application.yml` 已有 `app.ai.providers` 配置与 jdbc 记忆 schema 初始化（见 Task 8）。**因此 Task 8 的 application.yml 配置实际是本测试的前置**——若本测试因缺少 provider 配置或 ChatMemory bean 启动失败，先完成 Task 8 的 application.yml 部分再回来跑。建议执行顺序：先做 Task 8 的 Step 1（application.yml），再做 Task 7 实现与测试。

- [ ] **Step 6: Commit**

```bash
git add intelligent-server
git commit -m "feat: 会话管理接口与归属校验

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 8: 配置、ModelController、ChatController（SSE）与验收

**Files:**
- Modify: `intelligent-server/src/main/resources/application.yml`
- Create: `intelligent-server/src/main/java/com/intelligent/server/controller/ModelController.java`
- Create: `intelligent-server/src/main/java/com/intelligent/server/controller/ChatController.java`
- Test: `intelligent-server/src/test/java/com/intelligent/server/controller/ChatFlowTest.java`
- Create: `http/chat.http`

- [ ] **Step 1: 配置 application.yml（Task 7 的前置）**

在 `intelligent-server/src/main/resources/application.yml` 增加（与现有 spring/app/mybatis 同级合并）：

```yaml
spring:
  ai:
    chat:
      memory:
        repository:
          jdbc:
            initialize-schema: always   # 自动创建 SPRING_AI_CHAT_MEMORY 表

app:
  ai:
    providers:
      - name: glm
        base-url: https://open.bigmodel.cn/api/paas/v4
        api-key: ${GLM_API_KEY:dummy-key}
        models:
          - name: glm-5.1
            vision: true
            tools: true
      - name: minimax
        base-url: https://api.minimaxi.com/v1
        api-key: ${MINIMAX_API_KEY:dummy-key}
        models:
          - name: minimax-3
            vision: false
            tools: true
```

说明：api-key 用环境变量占位（`${GLM_API_KEY:dummy-key}`），dummy 默认值保证无密钥也能启动（注册表只构建 ChatClient 不发请求，真实调用才需要有效 key）。

- [ ] **Step 2: 实现 ModelController**

```java
package com.intelligent.server.controller;

import com.intelligent.ai.model.ModelInfo;
import com.intelligent.ai.model.ModelRouter;
import com.intelligent.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/models")
@RequiredArgsConstructor
public class ModelController {

    private final ModelRouter modelRouter;

    @GetMapping
    public Result<List<ModelInfo>> list() {
        return Result.ok(modelRouter.listModels());
    }
}
```

- [ ] **Step 3: 实现 ChatController（SSE）**

```java
package com.intelligent.server.controller;

import com.intelligent.ai.chat.ChatService;
import com.intelligent.common.context.UserContext;
import com.intelligent.domain.dto.chat.ChatRequest;
import com.intelligent.server.service.ConversationService;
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

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody @Valid ChatRequest req) {
        Long userId = UserContext.getUserId();
        // 校验会话归属（抛 BizException 则由全局处理；SSE 建立前抛出即返回普通错误响应）
        conversationService.verifyOwnership(req.getConversationId());
        return chatService.stream(req.getProvider(), req.getModel(),
                req.getConversationId(), req.getContent(), userId);
    }
}
```

注：UserContext 由 JwtAuthFilter 在请求线程设置。SSE 的 Flux 在订阅时可能切换线程，但 ChatService.stream() 已在控制器方法体（请求线程）内同步读取 userId 并传入，避免 ThreadLocal 跨线程丢失。verifyOwnership 也在请求线程执行。

- [ ] **Step 4: 写 ChatFlowTest（用 Mock ChatModel bean 验证 SSE 全链路，无真实 API）**

`ChatFlowTest.java`：用 `@MockBean`/`@TestConfiguration` 替换 `ModelRouter`，使其返回基于 mock ChatModel 的 ChatClient，从而验证 SSE 端点 + 鉴权 + 落库，不发真实请求。

```java
package com.intelligent.server.controller;

import com.intelligent.ai.model.ModelRouter;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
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

    @Autowired
    MockMvc mockMvc;

    @TestConfiguration
    static class MockModelConfig {
        @Bean
        @Primary
        ModelRouter mockModelRouter() {
            ModelRouter router = mock(ModelRouter.class);
            ChatModel chatModel = mock(ChatModel.class);
            when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                    .thenReturn(Flux.just(
                            new ChatResponse(List.of(new Generation(new AssistantMessage("你好")))),
                            new ChatResponse(List.of(new Generation(new AssistantMessage("，世界")))))); 
            when(router.route(any(), any())).thenReturn(ChatClient.create(chatModel));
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
        Number convId = JsonPath.read(created, "$.data.id");

        // SSE 流式问答（异步：先拿 mvcResult 再 asyncDispatch）
        MvcResult mvcResult = mockMvc.perform(post("/api/chat/stream")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":" + convId + ",\"content\":\"在吗\",\"provider\":\"glm\",\"model\":\"glm-5.1\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String sse = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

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
```

注：SSE 在 Spring MVC 下走异步分发，故用 `request().asyncStarted()` + `asyncDispatch`。SSE 文本格式断言用 `event:message` / `event:done`（Spring 的 ServerSentEvent 序列化格式，冒号后可能有空格，必要时改成 `contains("message")` 等宽松匹配）。若 Mock 的 ChatModel 构造签名不符，按 Task 5 注释调整 mock 构造。

- [ ] **Step 5: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest=ChatFlowTest`
Expected: Tests run: 3, Failures: 0。

- [ ] **Step 6: 创建 http/chat.http 手动验证集**

```
### 登录拿 token
POST http://localhost:8080/api/auth/login
Content-Type: application/json

{"username": "demo", "password": "demo123456"}

### 可用模型列表
GET http://localhost:8080/api/models
Authorization: Bearer {{token}}

### 新建会话
POST http://localhost:8080/api/conversations
Content-Type: application/json
Authorization: Bearer {{token}}

{"title": "测试会话", "provider": "glm", "model": "glm-5.1"}

### 流式问答（需配置真实 GLM_API_KEY 环境变量）
POST http://localhost:8080/api/chat/stream
Content-Type: application/json
Authorization: Bearer {{token}}

{"conversationId": {{convId}}, "content": "用一句话介绍杭州", "provider": "glm", "model": "glm-5.1"}

### 会话消息历史
GET http://localhost:8080/api/conversations/{{convId}}/messages
Authorization: Bearer {{token}}
```

- [ ] **Step 7: 全量测试 + 启动验收**

Run:
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn clean test     # 期望全模块全绿
```
Expected: common 9 + ai-core (4+2+1=7) + server (此前 14 + ConversationControllerTest 3 + ChatFlowTest 3 = 20) 全部 0 失败。

启动验收（验证 SPRING_AI_CHAT_MEMORY 自动建表与 /api/models）：
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
docker compose up -d
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests -q
mvn -f intelligent-server/pom.xml spring-boot:run > /tmp/p2.log 2>&1 &
for i in $(seq 1 40); do grep -q "Tomcat started on port" /tmp/p2.log && break; sleep 2; done
grep "Tomcat started on port" /tmp/p2.log || tail -40 /tmp/p2.log
# 登录后查模型列表
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"username":"demo","password":"demo123456"}' | python3 -c 'import sys,json;print(json.load(sys.stdin).get("data",{}).get("token",""))' 2>/dev/null)
[ -z "$TOKEN" ] && curl -s -X POST http://localhost:8080/api/auth/register -H 'Content-Type: application/json' -d '{"username":"demo","password":"demo123456"}' && TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"username":"demo","password":"demo123456"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"]["token"])')
echo "模型列表:"; curl -s http://localhost:8080/api/models -H "Authorization: Bearer $TOKEN"
# 验证记忆表已建
docker exec intelligent-mysql mysql -uroot -proot123 -e "SHOW TABLES IN intelligent LIKE 'SPRING_AI_CHAT_MEMORY';" 2>/dev/null
lsof -ti:8080 | xargs kill -9 2>/dev/null
```
Expected: 启动成功；/api/models 返回 glm-5.1 与 minimax-3 两项；SPRING_AI_CHAT_MEMORY 表存在。真实大模型问答需配置 `GLM_API_KEY` 后用 http/chat.http 手动验证（不进 CI）。确认 8080 已释放。

- [ ] **Step 8: Commit**

```bash
git add intelligent-server http/chat.http
git commit -m "feat: 模型列表与 SSE 流式问答接口

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

## 自检记录

- **spec 覆盖**（阶段 2 后端部分 + 第 4 节）：
  - 多 Provider 配置驱动装配（ModelProviderProperties/Registry）✓ Task 4
  - ModelRouter 按 provider+model 路由 ✓ Task 4
  - GET /api/models 动态返回（含 vision/tools 标记）✓ Task 8
  - SSE 流式（message/error/done 事件；tool 事件类型预留，工具在阶段 4）✓ Task 5/8
  - 多轮记忆（MessageChatMemoryAdvisor + JdbcChatMemoryRepository 双存储）✓ Task 4/6/8
  - 会话管理 列表/新建/重命名/软删 + 消息历史 + 用户隔离 ✓ Task 7
  - 消息落库 t_message（含 interrupted 标记、tokenUsage）✓ Task 3/5
  - 第 7 节接口：/api/models、/api/chat/stream、/api/conversations* 全部实现 ✓
  - 第 8 节错误：SSE 中途错误发 error 事件 + 半截落库标记 interrupted ✓ Task 5
- **本阶段不含**（明确推迟）：前端（计划 2b）、自动生成会话标题、DashScope/Ollama provider、多模态图片、Token 统计接口（阶段 5）、工具调用 tool 事件（阶段 4）。
- **测试策略**：单元（ModelRouter/Registry/ChatService 用 Mockito + Mock ChatModel，零真实 API）；集成（Mapper/Controller 用 Testcontainers MySQL）；SSE 全链路用 Mock ChatModel bean；真实模型用 @disabled/手动 http 文件。符合 spec 第 9 节。
- **API 风险**：所有 Spring AI 具体构造器/getter 签名标注「以本机 jar 为准调整实现/测试辅助，不改断言语义」；Task 1 探针先行验证关键类坐标。
- **执行顺序提示**：Task 7 的集成测试依赖 Task 8 Step 1 的 application.yml provider 配置（完整上下文启动需要）。建议执行到 Task 7 前先落地 Task 8 Step 1，或按 subagent 执行时在 Task 7 prompt 中包含 application.yml 配置。
- **类型一致性**：ConversationVO.from/MessageVO.from、ModelInfo(record provider/model/vision/tools)、ChatService.stream(provider,model,conversationId,content,userId) 签名在各 Task 测试与实现中一致；ModelRouter.route/listModels 一致；SseEvent 常量一致。
