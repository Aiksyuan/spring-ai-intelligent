# 阶段 3a：RAG 知识库后端 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 后端实现 RAG 知识库：知识库 CRUD、文档上传与异步 ETL（Tika 解析 → 切块 → embedding → 写入向量库）、可插拔向量库（Redis Stack 默认 / Milvus 可切）、按 kb 检索增强问答、纯检索调试接口。核心逻辑用 Mock EmbeddingModel + Testcontainers（MySQL + Redis Stack）测试，不依赖真实 embedding API。

**Architecture:** RAG 能力放在 `intelligent-ai-core` 的 `rag` 包。向量库经 Spring AI `VectorStore` 接口抽象，`@ConditionalOnProperty(app.rag.vector-store.type)` 装配 RedisVectorStore 或 MilvusVectorStore。EmbeddingModel 用 spring-ai-alibaba DashScope（text-embedding-v3）。文档解析 Tika，切块 TokenTextSplitter（中文标点 + chunkSize 800）。检索经 `QuestionAnswerAdvisor`（按 kbId + userId 过滤）在 ChatClient 调用时按需挂载。知识库/文档元数据在 MySQL（t_knowledge_base / t_kb_document），向量在向量库。

**Tech Stack:** 在已有栈基础上新增：spring-ai-redis-store / spring-ai-starter-vector-store-redis、spring-ai-milvus-store、spring-ai-tika-document-reader、spring-ai-vector-store-advisor（如核心未含）、spring-ai-alibaba DashScope embedding。Redis Stack（含 RediSearch）、Milvus 经 docker-compose。

**关键设计决策（已与用户确认）：**
1. **向量库 Redis + Milvus 双实现**（配置切换）：业务只依赖 `VectorStore` 接口；`VectorStoreConfig` 用 `@ConditionalOnProperty` 按 `app.rag.vector-store.type=redis|milvus` 装配对应 bean。**自动化集成测试跑 Redis**（Testcontainers Redis Stack）；**Milvus 提供配置 + docker 服务 + 手动验收**（Milvus Testcontainers 需 etcd+minio，CI 化代价过高）。两者均可用、可切换。
2. **本计划只做后端（3a）**；知识库管理前端页是 3b，待 3a 验收后写。
3. **Embedding**：DashScope text-embedding-v3（真实摄入需 `DASHSCOPE_API_KEY`）。测试用固定向量的 Mock EmbeddingModel，零真实 API。
4. **RAG 聊天集成**：`/api/chat/stream` 请求体加可选 `kbId`；ChatService 在 kbId 存在时按 kb 检索增强（QuestionAnswerAdvisor + 过滤）。kb 归属在 Controller 校验。
5. **文件存储**：`FileStorage` 接口 + 本地磁盘实现（路径配置化），生产可换 OSS。

**前置条件：** 阶段 1/2a/2b 已合入 main。构建 `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`；Docker(OrbStack) 运行（Testcontainers + 本机已配 `~/.docker-java.properties` api.version=1.41）。

**对应 spec：** 第 5.2 节、第 6 节（t_knowledge_base / t_kb_document）、第 7 节 kb 接口、第 9 节测试策略、第 10 节阶段 3 后端。

**重要 API（基于 Spring AI 1.1.x 文档核实，具体坐标/客户端类型由 Task 1 探针确认）：**
- 向量库写入/检索：`vectorStore.add(List<Document>)`、`vectorStore.delete(Filter.Expression)`、`vectorStore.similaritySearch(SearchRequest.builder().query(q).topK(5).similarityThreshold(0.5).filterExpression("kbId == 'x' && userId == 'y'").build())`。
- RedisVectorStore：`RedisVectorStore.builder(jedisPooled, embeddingModel).indexName(...).prefix(...).metadataFields(MetadataField.tag("kbId"), MetadataField.tag("docId"), MetadataField.tag("userId"), MetadataField.text("filename")).initializeSchema(true).build()`。注意 metadata 过滤字段须声明为 tag。
- Tika：`new TikaDocumentReader(resource).read()` → `List<Document>`。
- 切块：`TokenTextSplitter.builder().withChunkSize(800).withMinChunkSizeChars(350).withPunctuationMarks(List.of('。','？','！','；','.','?','!','\n')).build().apply(docs)`。
- RAG：`QuestionAnswerAdvisor.builder(vectorStore).searchRequest(SearchRequest.builder().topK(5).similarityThreshold(0.5).filterExpression(expr).build()).build()`，运行时经 `chatClient.prompt().advisors(qaAdvisor)` 挂载。
- `Document(String content, Map<String,Object> metadata)`；`Document.getText()` 取内容，`getMetadata()` 取元数据。
- EmbeddingModel 是接口：测试自定义 Mock 实现 `embed`/`dimensions`。
- 版本敏感：凡 Spring AI 具体 API/坐标，编译/测试报错时以本机 `~/.m2` jar 为准调整实现与测试辅助，**不改断言语义**，并在报告说明。

---

## 文件结构总览

```
spring-ai-intelligent/
├── pom.xml                                      # Task 1：RAG 相关依赖管理
├── docker-compose.yml                           # 加 redis-stack + milvus（及 milvus 依赖 etcd/minio）
├── docker/mysql/init/03-kb-schema.sql           # t_knowledge_base + t_kb_document
├── http/kb.http
├── intelligent-domain/
│   └── src/main/java/com/intelligent/domain/
│       ├── entity/{KnowledgeBase, KbDocument}.java
│       ├── mapper/{KnowledgeBaseMapper, KbDocumentMapper}.java
│       └── dto/kb/{CreateKbRequest, KbVO, KbDocumentVO, SearchRequest(DTO), SearchHitVO}.java
├── intelligent-ai-core/
│   ├── pom.xml                                  # 加 redis/milvus store、tika、dashscope embedding
│   └── src/main/java/com/intelligent/ai/rag/
│       ├── VectorStoreConfig.java               # @ConditionalOnProperty redis|milvus
│       ├── EmbeddingConfig.java                 # DashScope embedding bean
│       ├── FileStorage.java + LocalFileStorage.java
│       ├── DocumentEtlService.java              # Tika+split+embed+store，异步状态
│       └── RagRetrievalService.java             # similaritySearch + filter
└── intelligent-server/
    ├── src/main/java/com/intelligent/server/
    │   ├── controller/KnowledgeBaseController.java
    │   └── service/KnowledgeBaseService.java
    ├── src/main/resources/application.yml        # app.rag.* + dashscope + 向量库
    └── src/test/...                              # 各测试 + 测试 schema 追加
```

---

### Task 1: RAG 依赖、向量库 docker 服务与探针

**Files:**
- Modify: `pom.xml`（dependencyManagement 视需要）
- Modify: `intelligent-ai-core/pom.xml`（RAG 依赖）
- Modify: `intelligent-server/pom.xml`（向量库 starter / dashscope starter 视装配方式）
- Modify: `docker-compose.yml`（redis-stack + milvus）
- Create: `intelligent-ai-core/src/main/java/com/intelligent/ai/rag/RagProbe.java`（临时探针，验证后删）

- [ ] **Step 1: ai-core 加 RAG 依赖**

在 `intelligent-ai-core/pom.xml` `<dependencies>` 增加（坐标以 spring-ai-bom 1.1.2 为准，探针验证）：

```xml
<!-- 向量库（手动装配两种实现，故用非 starter 的 store 库 + 自写 @ConditionalOnProperty bean） -->
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-redis-store</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-milvus-store</artifactId>
</dependency>
<!-- 文档解析 -->
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-tika-document-reader</artifactId>
</dependency>
<!-- RAG advisor（若 spring-ai-client-chat 未含 QuestionAnswerAdvisor 才需要） -->
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-advisors-vector-store</artifactId>
</dependency>
<!-- DashScope embedding（spring-ai-alibaba） -->
<dependency>
    <groupId>com.alibaba.cloud.ai</groupId>
    <artifactId>spring-ai-alibaba-starter-dashscope</artifactId>
    <version>${spring-ai-alibaba.version}</version>
</dependency>
```

在父 `pom.xml` `<properties>` 加 `<spring-ai-alibaba.version>1.1.0.0</spring-ai-alibaba.version>`（以实际可解析的 1.1.x 为准）。

注：QuestionAnswerAdvisor 的真实坐标在 1.1.x 可能是 `spring-ai-advisors-vector-store` 或已并入 `spring-ai-client-chat`；DashScope embedding 的 artifactId/groupId 与版本以 spring-ai-alibaba 实际为准。探针（Step 4）暴露缺失类，按需调整坐标。Milvus store 的客户端依赖（milvus-sdk-java）应由 spring-ai-milvus-store 传递。

- [ ] **Step 2: docker-compose 加 redis-stack 与 milvus**

`docker-compose.yml` `services:` 下增加（与现有 mysql 同级）：

```yaml
  redis-stack:
    image: redis/redis-stack:latest
    container_name: intelligent-redis
    ports:
      - "16379:6379"     # Redis
      - "18001:8001"     # RedisInsight
    volumes:
      - intelligent-redis-data:/data

  etcd:
    image: quay.io/coreos/etcd:v3.5.5
    container_name: intelligent-milvus-etcd
    environment:
      - ETCD_AUTO_COMPACTION_MODE=revision
      - ETCD_AUTO_COMPACTION_RETENTION=1000
      - ETCD_QUOTA_BACKEND_BYTES=4294967296
    command: etcd -advertise-client-urls=http://127.0.0.1:2379 -listen-client-urls http://0.0.0.0:2379 --data-dir /etcd

  minio:
    image: minio/minio:RELEASE.2023-03-20T20-16-18Z
    container_name: intelligent-milvus-minio
    environment:
      MINIO_ACCESS_KEY: minioadmin
      MINIO_SECRET_KEY: minioadmin
    command: minio server /minio_data
    healthcheck:
      test: ["CMD", "curl", "-f", "http://localhost:9000/minio/health/live"]
      interval: 30s
      timeout: 20s
      retries: 3

  milvus:
    image: milvusdb/milvus:v2.4.5
    container_name: intelligent-milvus
    command: ["milvus", "run", "standalone"]
    environment:
      ETCD_ENDPOINTS: etcd:2379
      MINIO_ADDRESS: minio:9000
    ports:
      - "19530:19530"
      - "9091:9091"
    depends_on:
      - etcd
      - minio
```

并在文件末尾 `volumes:` 下加 `intelligent-redis-data:`。

注：Milvus 默认开发用 Redis 即可，Milvus 服务仅在切换到 milvus profile 时需要。日常开发 `docker compose up -d mysql redis-stack` 即可，无需起 milvus。

- [ ] **Step 3: server pom 视装配需要补依赖**

向量库用手动 bean（ai-core 已引 store 库），server 无需额外向量 starter。若 DashScope embedding 用的是 alibaba **starter**（自动装配 EmbeddingModel），它已在 ai-core；确认 server 能拿到 EmbeddingModel bean。无需改 server pom 则跳过。

- [ ] **Step 4: 探针验证关键类**

`intelligent-ai-core/src/main/java/com/intelligent/ai/rag/RagProbe.java`：

```java
package com.intelligent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;

import java.util.List;
import java.util.Map;

/** 临时探针：验证 RAG 关键类编译期可解析，Task 1 结束前删除。 */
class RagProbe {
    void probe(VectorStore vs, EmbeddingModel em) {
        Document d = new Document("text", Map.of("kbId", "1"));
        TokenTextSplitter splitter = TokenTextSplitter.builder().withChunkSize(800).build();
        List<Document> chunks = splitter.apply(List.of(d));
        vs.add(chunks);
        SearchRequest req = SearchRequest.builder().query("q").topK(5)
                .similarityThreshold(0.5).filterExpression("kbId == '1'").build();
        List<Document> hits = vs.similaritySearch(req);
        Class<?> qa = QuestionAnswerAdvisor.class;
        Class<?> tika = TikaDocumentReader.class;
        Class<?> rvs = RedisVectorStore.class;
        Filter.Expression e = null;
    }
}
```

- [ ] **Step 5: 编译验证**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am compile`
Expected: BUILD SUCCESS。逐一解决不可解析的 import（调整 artifactId/包名），记录最终坐标。QuestionAnswerAdvisor 包路径在 1.1.x 可能为 `org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor` 或 `...advisor.RetrievalAugmentationAdvisor`——以实际为准并在报告记录。

- [ ] **Step 6: 删探针并重新编译**

```bash
rm intelligent-ai-core/src/main/java/com/intelligent/ai/rag/RagProbe.java
export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am compile
```

- [ ] **Step 7: Commit**

```bash
git add pom.xml intelligent-ai-core/pom.xml intelligent-server/pom.xml docker-compose.yml
git commit -m "feat: RAG 依赖与向量库 docker 服务

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 2: 知识库/文档实体、DTO 与 DDL

**Files:**
- Create: `intelligent-domain/.../entity/KnowledgeBase.java`、`entity/KbDocument.java`
- Create: `intelligent-domain/.../dto/kb/{CreateKbRequest, KbVO, KbDocumentVO, KbSearchRequest, SearchHitVO}.java`
- Create: `docker/mysql/init/03-kb-schema.sql`
- Modify: `intelligent-server/src/test/resources/sql/schema.sql`（追加两表）

- [ ] **Step 1: 实体**

`KnowledgeBase.java`：

```java
package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KnowledgeBase {
    private Long id;
    private Long userId;
    private String name;
    private String description;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
```

`KbDocument.java`：

```java
package com.intelligent.domain.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbDocument {
    private Long id;
    private Long kbId;
    private String filename;
    private String filePath;
    private String status;        // PARSING / READY / FAILED
    private Integer chunkCount;
    private String failReason;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
```

- [ ] **Step 2: DTO**

`CreateKbRequest.java`：

```java
package com.intelligent.domain.dto.kb;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateKbRequest {
    @NotBlank(message = "知识库名称不能为空")
    @Size(max = 64, message = "名称最长 64 字符")
    private String name;

    @Size(max = 255, message = "描述最长 255 字符")
    private String description;
}
```

`KbVO.java`：

```java
package com.intelligent.domain.dto.kb;

import com.intelligent.domain.entity.KnowledgeBase;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbVO {
    private Long id;
    private String name;
    private String description;
    private LocalDateTime updatedTime;

    public static KbVO from(KnowledgeBase kb) {
        KbVO vo = new KbVO();
        vo.setId(kb.getId());
        vo.setName(kb.getName());
        vo.setDescription(kb.getDescription());
        vo.setUpdatedTime(kb.getUpdatedTime());
        return vo;
    }
}
```

`KbDocumentVO.java`：

```java
package com.intelligent.domain.dto.kb;

import com.intelligent.domain.entity.KbDocument;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class KbDocumentVO {
    private Long id;
    private String filename;
    private String status;
    private Integer chunkCount;
    private String failReason;
    private LocalDateTime createdTime;

    public static KbDocumentVO from(KbDocument d) {
        KbDocumentVO vo = new KbDocumentVO();
        vo.setId(d.getId());
        vo.setFilename(d.getFilename());
        vo.setStatus(d.getStatus());
        vo.setChunkCount(d.getChunkCount());
        vo.setFailReason(d.getFailReason());
        vo.setCreatedTime(d.getCreatedTime());
        return vo;
    }
}
```

`KbSearchRequest.java`（检索调试接口入参）：

```java
package com.intelligent.domain.dto.kb;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class KbSearchRequest {
    @NotBlank(message = "查询内容不能为空")
    private String query;
    private Integer topK = 5;
}
```

`SearchHitVO.java`：

```java
package com.intelligent.domain.dto.kb;

import lombok.Data;

@Data
public class SearchHitVO {
    private String content;
    private String filename;
    private Double score;
}
```

- [ ] **Step 3: DDL**

`docker/mysql/init/03-kb-schema.sql`：

```sql
CREATE TABLE IF NOT EXISTS t_knowledge_base (
    id           BIGINT       NOT NULL PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(255) NULL,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库';

CREATE TABLE IF NOT EXISTS t_kb_document (
    id           BIGINT       NOT NULL PRIMARY KEY,
    kb_id        BIGINT       NOT NULL,
    filename     VARCHAR(255) NOT NULL,
    file_path    VARCHAR(512) NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'PARSING',
    chunk_count  INT          NULL,
    fail_reason  VARCHAR(512) NULL,
    created_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_kb (kb_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '知识库文档';
```

- [ ] **Step 4: 测试 schema 追加**

把上面两条 `CREATE TABLE` 原样追加到 `intelligent-server/src/test/resources/sql/schema.sql` 末尾。

- [ ] **Step 5: 编译 + Commit**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-domain -am compile`

```bash
git add intelligent-domain docker/mysql/init/03-kb-schema.sql intelligent-server/src/test/resources/sql/schema.sql
git commit -m "feat: 知识库与文档实体、DTO 及 DDL

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 3: KnowledgeBaseMapper + KbDocumentMapper（TDD Testcontainers）

**Files:**
- Test: `intelligent-server/src/test/java/com/intelligent/server/mapper/{KnowledgeBaseMapperTest, KbDocumentMapperTest}.java`
- Create: `intelligent-domain/.../mapper/KnowledgeBaseMapper.java`、`mapper/KbDocumentMapper.java`

- [ ] **Step 1: 写失败测试 KnowledgeBaseMapperTest**

```java
package com.intelligent.server.mapper;

import com.intelligent.domain.entity.KnowledgeBase;
import com.intelligent.domain.mapper.KnowledgeBaseMapper;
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
class KnowledgeBaseMapperTest {

    @Container @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    KnowledgeBaseMapper kbMapper;

    private KnowledgeBase kb(long id, long userId, String name) {
        KnowledgeBase k = new KnowledgeBase();
        k.setId(id); k.setUserId(userId); k.setName(name); k.setDescription("desc");
        return k;
    }

    @Test
    void insertSelectListDelete() {
        kbMapper.insert(kb(1L, 100L, "KB-A"));
        kbMapper.insert(kb(2L, 100L, "KB-B"));
        kbMapper.insert(kb(3L, 999L, "他人"));

        assertThat(kbMapper.selectById(1L).getName()).isEqualTo("KB-A");
        List<KnowledgeBase> list = kbMapper.listByUser(100L);
        assertThat(list).extracting(KnowledgeBase::getId).containsExactlyInAnyOrder(1L, 2L);

        assertThat(kbMapper.deleteByIdAndUser(1L, 101L)).isEqualTo(0); // 非属主
        assertThat(kbMapper.deleteByIdAndUser(1L, 100L)).isEqualTo(1);
        assertThat(kbMapper.listByUser(100L)).extracting(KnowledgeBase::getId).containsExactly(2L);
    }
}
```

- [ ] **Step 2: 写失败测试 KbDocumentMapperTest**

```java
package com.intelligent.server.mapper;

import com.intelligent.domain.entity.KbDocument;
import com.intelligent.domain.mapper.KbDocumentMapper;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@MybatisTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Sql("/sql/schema.sql")
class KbDocumentMapperTest {

    @Container @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    KbDocumentMapper docMapper;

    private KbDocument doc(long id, long kbId, String name) {
        KbDocument d = new KbDocument();
        d.setId(id); d.setKbId(kbId); d.setFilename(name);
        d.setFilePath("/tmp/" + name); d.setStatus("PARSING");
        return d;
    }

    @Test
    void insertUpdateStatusListDelete() {
        docMapper.insert(doc(1L, 50L, "a.pdf"));
        docMapper.insert(doc(2L, 50L, "b.txt"));
        assertThat(docMapper.listByKb(50L)).hasSize(2);

        docMapper.updateStatus(1L, "READY", 12, null);
        KbDocument d = docMapper.selectById(1L);
        assertThat(d.getStatus()).isEqualTo("READY");
        assertThat(d.getChunkCount()).isEqualTo(12);

        docMapper.updateStatus(2L, "FAILED", null, "解析失败");
        assertThat(docMapper.selectById(2L).getFailReason()).isEqualTo("解析失败");

        docMapper.deleteById(1L);
        assertThat(docMapper.listByKb(50L)).extracting(KbDocument::getId).containsExactly(2L);
    }
}
```

- [ ] **Step 3: 运行确认编译失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest='KnowledgeBaseMapperTest,KbDocumentMapperTest' -Dsurefire.failIfNoSpecifiedTests=false`

- [ ] **Step 4: 实现 KnowledgeBaseMapper**

```java
package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.KnowledgeBase;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface KnowledgeBaseMapper {

    @Insert("INSERT INTO t_knowledge_base(id, user_id, name, description) " +
            "VALUES(#{id}, #{userId}, #{name}, #{description})")
    int insert(KnowledgeBase kb);

    @Select("SELECT * FROM t_knowledge_base WHERE id = #{id}")
    KnowledgeBase selectById(Long id);

    @Select("SELECT * FROM t_knowledge_base WHERE user_id = #{userId} ORDER BY updated_time DESC")
    List<KnowledgeBase> listByUser(Long userId);

    @Delete("DELETE FROM t_knowledge_base WHERE id = #{id} AND user_id = #{userId}")
    int deleteByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);
}
```

- [ ] **Step 5: 实现 KbDocumentMapper**

```java
package com.intelligent.domain.mapper;

import com.intelligent.domain.entity.KbDocument;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface KbDocumentMapper {

    @Insert("INSERT INTO t_kb_document(id, kb_id, filename, file_path, status) " +
            "VALUES(#{id}, #{kbId}, #{filename}, #{filePath}, #{status})")
    int insert(KbDocument doc);

    @Select("SELECT * FROM t_kb_document WHERE id = #{id}")
    KbDocument selectById(Long id);

    @Select("SELECT * FROM t_kb_document WHERE kb_id = #{kbId} ORDER BY id DESC")
    List<KbDocument> listByKb(Long kbId);

    @Update("UPDATE t_kb_document SET status = #{status}, chunk_count = #{chunkCount}, fail_reason = #{failReason} " +
            "WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("chunkCount") Integer chunkCount, @Param("failReason") String failReason);

    @Delete("DELETE FROM t_kb_document WHERE id = #{id}")
    int deleteById(Long id);
}
```

- [ ] **Step 6: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest='KnowledgeBaseMapperTest,KbDocumentMapperTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: KnowledgeBaseMapperTest 1 + KbDocumentMapperTest 1 = 2 测试通过（真实 MySQL）。

- [ ] **Step 7: Commit**

```bash
git add intelligent-domain intelligent-server
git commit -m "feat: 知识库与文档 Mapper 及集成测试

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 4: 可插拔 VectorStore 配置 + Embedding 配置 + 测试 Embedding

**Files:**
- Create: `intelligent-ai-core/.../rag/VectorStoreConfig.java`
- Create: `intelligent-ai-core/.../rag/RagProperties.java`
- Create: `intelligent-ai-core/src/test/java/com/intelligent/ai/rag/TestEmbeddingModel.java`（测试用固定向量 embedding，供后续 RAG 测试复用）
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/rag/VectorStoreConfigTest.java`

设计：`RagProperties`（`app.rag`）含 `vectorStore.type`(redis|milvus)、redis(host/port)、milvus(host/port/collection)、retrieval(topK/similarityThreshold)、indexName。`VectorStoreConfig` 用 `@ConditionalOnProperty(name="app.rag.vector-store.type", havingValue="redis", matchIfMissing=true)` 装配 RedisVectorStore（用 JedisPooled），`havingValue="milvus"` 装配 MilvusVectorStore。两者都依赖 `EmbeddingModel`（DashScope，运行时由 alibaba starter 自动装配；测试用 TestEmbeddingModel）。

VectorStoreConfigTest 用 ApplicationContextRunner + Testcontainers Redis Stack + TestEmbeddingModel 验证 type=redis 时装配出可用的 RedisVectorStore（能 add + similaritySearch）。Milvus 装配不在自动化测试内（手动验收，见 Task 10）。

- [ ] **Step 1: 写 TestEmbeddingModel（固定确定性向量）**

```java
package com.intelligent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.Embedding;

import java.util.ArrayList;
import java.util.List;

/** 测试用：把文本哈希成固定维度的确定性向量，避免依赖真实 embedding API。 */
public class TestEmbeddingModel implements EmbeddingModel {

    private static final int DIM = 384;

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    public float[] embed(String text) {
        float[] v = new float[DIM];
        int h = text == null ? 0 : text.hashCode();
        for (int i = 0; i < DIM; i++) {
            v[i] = (float) Math.sin((h % 1000) * 0.001 + i);
        }
        return v;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        List<String> inputs = request.getInstructions();
        for (int i = 0; i < inputs.size(); i++) {
            out.add(new Embedding(embed(inputs.get(i)), i));
        }
        return new EmbeddingResponse(out);
    }

    @Override
    public int dimensions() {
        return DIM;
    }
}
```

注：`EmbeddingModel` 接口方法签名以本机 spring-ai jar 为准（embed/call/dimensions 的确切签名、Embedding/EmbeddingResponse 构造器可能不同）。调整 TestEmbeddingModel 使其编译且 dimensions 一致即可。

- [ ] **Step 2: 写 RagProperties**

```java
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
```

- [ ] **Step 3: 写 VectorStoreConfig**

```java
package com.intelligent.ai.rag;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPooled;

@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class VectorStoreConfig {

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "redis", matchIfMissing = true)
    public VectorStore redisVectorStore(EmbeddingModel embeddingModel, RagProperties props) {
        JedisPooled jedis = new JedisPooled(props.getVectorStore().getHost(), props.getVectorStore().getPort());
        return RedisVectorStore.builder(jedis, embeddingModel)
                .indexName(props.getIndexName())
                .metadataFields(
                        MetadataField.tag("kbId"),
                        MetadataField.tag("docId"),
                        MetadataField.tag("userId"),
                        MetadataField.text("filename"))
                .initializeSchema(true)
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.rag.vector-store.type", havingValue = "milvus")
    public VectorStore milvusVectorStore(EmbeddingModel embeddingModel, RagProperties props) {
        // Milvus 装配：用 spring-ai-milvus-store 的 MilvusVectorStore.builder + MilvusServiceClient
        // 具体构造以 spring-ai-milvus-store 实际 API 为准（探针/实现时确认）。
        // 仅在 app.rag.vector-store.type=milvus 时激活；自动化测试用 redis，milvus 手动验收。
        throw new UnsupportedOperationException("Milvus 装配在实现时按 spring-ai-milvus-store API 补全");
    }
}
```

注：Milvus 的 `milvusVectorStore` bean 在本任务先留占位（抛异常），在 **Step 5** 按真实 API 补全（因为它不进自动化测试，但必须能装配——切到 milvus profile 启动不报错）。RedisVectorStore 的 `MetadataField` 内部类路径、JedisPooled 构造以实际 jar 为准。

- [ ] **Step 4: 写 VectorStoreConfigTest（Testcontainers Redis Stack）**

```java
package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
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
        @Bean EmbeddingModel embeddingModel() { return new TestEmbeddingModel(); }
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
                    assertThat(hits.get(0).getMetadata().get("kbId")).isEqualTo("1");
                });
    }
}
```

注：相似度阈值在测试里不设（TestEmbeddingModel 是哈希向量，余弦相似度不保证高），只验证 filterExpression 生效（只返回 kbId==1 的文档）。RedisVectorStore 需要 RediSearch（redis-stack 镜像自带）。

- [ ] **Step 5: 补全 Milvus bean（按 spring-ai-milvus-store 真实 API）**

把 Step 3 的 `milvusVectorStore` 占位实现替换为真实装配（用 `MilvusVectorStore.builder(milvusServiceClient, embeddingModel).collectionName(...).initializeSchema(true)...build()`，client 用 `io.milvus.client.MilvusServiceClient` + `ConnectParam`）。具体 API 以 jar 为准。该 bean 不进自动化测试，Task 10 手动验收切 milvus 启动 + 检索一次。若 spring-ai-milvus-store 的 builder 签名不明，实现时查 jar 或 spring-ai 文档确认。

- [ ] **Step 6: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=VectorStoreConfigTest`
Expected: 1 测试通过（真实 Redis Stack 容器；首次拉镜像较慢）。

- [ ] **Step 7: Commit**

```bash
git add intelligent-ai-core
git commit -m "feat: 可插拔向量库配置（Redis/Milvus）与测试 Embedding

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 5: FileStorage 接口与本地实现（TDD）

**Files:**
- Create: `intelligent-ai-core/.../rag/FileStorage.java`、`rag/LocalFileStorage.java`
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/rag/LocalFileStorageTest.java`

- [ ] **Step 1: 写失败测试**

```java
package com.intelligent.ai.rag;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LocalFileStorageTest {

    @Test
    void storeAndResolve(@TempDir Path tmp) throws Exception {
        LocalFileStorage storage = new LocalFileStorage(tmp.toString());
        String stored = storage.store("hello.txt",
                new ByteArrayInputStream("你好世界".getBytes(StandardCharsets.UTF_8)));
        assertThat(stored).isNotBlank();
        Path resolved = storage.resolve(stored);
        assertThat(Files.exists(resolved)).isTrue();
        assertThat(Files.readString(resolved)).isEqualTo("你好世界");
        // 文件名应保留原始扩展名，便于 Tika 识别类型
        assertThat(stored).endsWith(".txt");
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=LocalFileStorageTest`

- [ ] **Step 3: 实现 FileStorage + LocalFileStorage**

`FileStorage.java`：

```java
package com.intelligent.ai.rag;

import java.io.InputStream;
import java.nio.file.Path;

/** 文件存储抽象，默认本地磁盘，生产可换 OSS。 */
public interface FileStorage {
    /** 存储文件，返回相对存储标识（含原扩展名）。 */
    String store(String originalFilename, InputStream content);

    /** 把存储标识解析为可读取的本地路径（OSS 实现可先下载到临时文件）。 */
    Path resolve(String storedId);
}
```

`LocalFileStorage.java`：

```java
package com.intelligent.ai.rag;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(String rootDir) {
        this.root = Paths.get(rootDir);
        FileUtil.mkdir(this.root.toFile());
    }

    @Override
    public String store(String originalFilename, InputStream content) {
        String ext = FileUtil.extName(originalFilename);
        String id = IdUtil.getSnowflakeNextId() + (ext == null || ext.isBlank() ? "" : "." + ext);
        Path target = root.resolve(id);
        try {
            Files.copy(content, target);
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件存储失败：" + e.getMessage());
        }
        return id;
    }

    @Override
    public Path resolve(String storedId) {
        return root.resolve(storedId);
    }
}
```

- [ ] **Step 4: 运行测试通过 + Commit**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=LocalFileStorageTest`（1 测试）

```bash
git add intelligent-ai-core
git commit -m "feat: FileStorage 接口与本地实现

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 6: 文档 ETL 服务（Tika + 切块 + 向量化入库，TDD Testcontainers Redis）

**Files:**
- Create: `intelligent-ai-core/.../rag/DocumentEtlService.java`
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/rag/DocumentEtlServiceTest.java`

设计：`ingest(docId, kbId, userId, filename, Path file)` 同步执行：Tika 读 → TokenTextSplitter 切块 → 给每个 chunk 附 metadata(kbId/docId/userId/filename) → `vectorStore.add(chunks)` → 返回 chunkCount。异步与状态更新放在 KnowledgeBaseService（Task 8，注入线程池调用本服务并更新 t_kb_document 状态），保持本服务纯粹可测。

- [ ] **Step 1: 写失败测试（Testcontainers Redis + TestEmbeddingModel）**

```java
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

    private VectorStore vectorStore() {
        JedisPooled jedis = new JedisPooled(redis.getHost(), redis.getMappedPort(6379));
        return RedisVectorStore.builder(jedis, new TestEmbeddingModel())
                .indexName("etl-test")
                .metadataFields(MetadataField.tag("kbId"), MetadataField.tag("docId"),
                        MetadataField.tag("userId"), MetadataField.text("filename"))
                .initializeSchema(true)
                .build();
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
```

注：metadata 值统一存字符串（kbId/docId/userId 用 String.valueOf），与 tag 过滤表达式 `kbId == '50'` 一致。

- [ ] **Step 2: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=DocumentEtlServiceTest`

- [ ] **Step 3: 实现 DocumentEtlService**

```java
package com.intelligent.ai.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;

@Service
public class DocumentEtlService {

    private final VectorStore vectorStore;

    public DocumentEtlService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    /** 解析 → 切块 → 打 metadata → 入向量库，返回 chunk 数。 */
    public int ingest(Long docId, Long kbId, Long userId, String filename, Path file) {
        TikaDocumentReader reader = new TikaDocumentReader(new FileSystemResource(file));
        List<Document> raw = reader.read();

        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(800)
                .withMinChunkSizeChars(350)
                .withPunctuationMarks(List.of('。', '？', '！', '；', '.', '?', '!', '\n'))
                .build();
        List<Document> chunks = splitter.apply(raw);

        for (Document c : chunks) {
            c.getMetadata().put("kbId", String.valueOf(kbId));
            c.getMetadata().put("docId", String.valueOf(docId));
            c.getMetadata().put("userId", String.valueOf(userId));
            c.getMetadata().put("filename", filename);
        }
        vectorStore.add(chunks);
        return chunks.size();
    }

    /** 删除某文档的所有向量（按 docId 过滤）。 */
    public void deleteByDoc(Long docId) {
        vectorStore.delete("docId == '" + docId + "'");
    }
}
```

注：`Document.getMetadata()` 是否可变以 jar 为准；若返回不可变 Map，改用 `Document.builder()` 重建带 metadata 的 chunk。`TokenTextSplitter.builder()` 方法名（withChunkSize 等）以 jar 为准。`vectorStore.delete(String)` 若不支持字符串表达式，用 `Filter.Expression` 重载。

- [ ] **Step 4: 运行测试通过 + Commit**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=DocumentEtlServiceTest`（1 测试，真实 Redis）

```bash
git add intelligent-ai-core
git commit -m "feat: 文档 ETL 服务（解析切块向量化）

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 7: RAG 检索服务（TDD Testcontainers Redis）

**Files:**
- Create: `intelligent-ai-core/.../rag/RagRetrievalService.java`
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/rag/RagRetrievalServiceTest.java`

设计：`search(kbId, userId, query, topK)` → `List<SearchHit>`（content/filename/score）；`buildKbAdvisor(kbId, userId)` → 构造带过滤表达式的 `QuestionAnswerAdvisor` 供 ChatService 挂载。过滤表达式 `kbId == '<kbId>' && userId == '<userId>'`（双重隔离）。

- [ ] **Step 1: 写失败测试**

```java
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

    private VectorStore vs() {
        JedisPooled jedis = new JedisPooled(redis.getHost(), redis.getMappedPort(6379));
        VectorStore store = RedisVectorStore.builder(jedis, new TestEmbeddingModel())
                .indexName("ret-test")
                .metadataFields(MetadataField.tag("kbId"), MetadataField.tag("docId"),
                        MetadataField.tag("userId"), MetadataField.text("filename"))
                .initializeSchema(true).build();
        store.add(List.of(
                new Document("用户A知识库内容：检索增强", Map.of("kbId", "1", "userId", "100", "filename", "a.txt")),
                new Document("用户B知识库内容：检索增强", Map.of("kbId", "2", "userId", "200", "filename", "b.txt"))));
        return store;
    }

    @Test
    void searchFiltersByKbAndUser() {
        RagRetrievalService svc = new RagRetrievalService(vs(), new RagProperties());
        // 命中用户100的kb1
        List<RagRetrievalService.SearchHit> hits = svc.search(1L, 100L, "检索增强", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).filename()).isEqualTo("a.txt");

        // 用户100访问kb2（非其所有/不同kb）应过滤为空
        assertThat(svc.search(2L, 100L, "检索增强", 5)).isEmpty();
    }

    @Test
    void buildKbAdvisorNotNull() {
        RagRetrievalService svc = new RagRetrievalService(vs(), new RagProperties());
        assertThat(svc.buildKbAdvisor(1L, 100L)).isNotNull();
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=RagRetrievalServiceTest`

- [ ] **Step 3: 实现 RagRetrievalService**

```java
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
```

注：`Document.getScore()`、`QuestionAnswerAdvisor.builder` 包路径以 jar 为准。搜索测试不设阈值（哈希向量），靠 filterExpression 验证隔离；buildKbAdvisor 设了阈值仅验证可构造（不发起真实问答）。

- [ ] **Step 4: 运行测试通过 + Commit**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=RagRetrievalServiceTest`（2 测试）

```bash
git add intelligent-ai-core
git commit -m "feat: RAG 检索服务与 kb 过滤 advisor

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 8: 知识库 Service + Controller（TDD MockMvc）

**Files:**
- Create: `intelligent-server/.../service/KnowledgeBaseService.java`
- Create: `intelligent-server/.../controller/KnowledgeBaseController.java`
- Modify: `intelligent-server/src/main/resources/application.yml`（app.rag + dashscope + 文件路径 + 异步线程池）
- Test: `intelligent-server/src/test/java/com/intelligent/server/controller/KnowledgeBaseControllerTest.java`

设计：KnowledgeBaseService 用 UserContext 隔离；`createKb/listKb/deleteKb(级联删文档+向量)`、`uploadDocument(kbId, MultipartFile)`（存文件→插 t_kb_document(PARSING)→异步 etl→READY/FAILED）、`listDocuments(kbId)`、`deleteDocument(kbId,docId)`（删向量+记录+文件）、`search(kbId, query, topK)`（调 RagRetrievalService）。所有 kb 操作先 verifyKbOwnership。异步用 Spring `@Async` 或注入 `ExecutorService`。

测试用 `@SpringBootTest` + Testcontainers MySQL **+ Redis Stack**（完整上下文需 VectorStore bean；用 `@ServiceConnection` 或属性指向 Redis 容器），上传一个小 txt，轮询文档状态变 READY，再 search 命中。EmbeddingModel 在测试上下文用 TestEmbeddingModel（`@TestConfiguration` 提供 `@Primary` bean 覆盖 DashScope）。

- [ ] **Step 1: application.yml 配置（本任务前置）**

`intelligent-server/src/main/resources/application.yml` 增加（合并到已有结构）：

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 20MB
      max-request-size: 20MB

app:
  rag:
    vector-store:
      type: redis
      host: localhost
      port: 16379
    retrieval:
      top-k: 5
      similarity-threshold: 0.5
    index-name: intelligent-kb
  storage:
    local-dir: ./data/uploads

# DashScope embedding（spring-ai-alibaba）
spring.ai.dashscope:
  api-key: ${DASHSCOPE_API_KEY:dummy-key}
  embedding:
    options:
      model: text-embedding-v3
```

注：dashscope 配置键以 spring-ai-alibaba 实际为准。`FileStorage`/`DocumentEtlService` 等 bean 需被装配——`DocumentEtlService`/`RagRetrievalService` 是 `@Service` 会被扫描；`FileStorage` 用 `@Bean`（在某 @Configuration 里 `new LocalFileStorage(props)`）。RagProperties 已由 VectorStoreConfig 的 @EnableConfigurationProperties 注册。新增一个 storage 配置项的 properties 或直接 @Value 注入 `app.storage.local-dir`。

- [ ] **Step 2: 写失败测试 KnowledgeBaseControllerTest**

```java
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
```

注：需要 awaitility 测试依赖（spring-boot-starter-test 通常已传递 org.awaitility）。若没有，在 server pom test scope 加 `org.awaitility:awaitility`。

- [ ] **Step 3: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest=KnowledgeBaseControllerTest -Dsurefire.failIfNoSpecifiedTests=false`

- [ ] **Step 4: 实现 KnowledgeBaseService**

```java
package com.intelligent.server.service;

import cn.hutool.core.util.IdUtil;
import com.intelligent.ai.rag.DocumentEtlService;
import com.intelligent.ai.rag.FileStorage;
import com.intelligent.ai.rag.RagRetrievalService;
import com.intelligent.common.context.UserContext;
import com.intelligent.common.exception.BizException;
import com.intelligent.common.result.ErrorCode;
import com.intelligent.domain.dto.kb.*;
import com.intelligent.domain.entity.KbDocument;
import com.intelligent.domain.entity.KnowledgeBase;
import com.intelligent.domain.mapper.KbDocumentMapper;
import com.intelligent.domain.mapper.KnowledgeBaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final KnowledgeBaseMapper kbMapper;
    private final KbDocumentMapper docMapper;
    private final FileStorage fileStorage;
    private final DocumentEtlService etlService;
    private final RagRetrievalService retrievalService;

    public KbVO create(CreateKbRequest req) {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setId(IdUtil.getSnowflakeNextId());
        kb.setUserId(UserContext.getUserId());
        kb.setName(req.getName());
        kb.setDescription(req.getDescription());
        kbMapper.insert(kb);
        return KbVO.from(kbMapper.selectById(kb.getId()));
    }

    public List<KbVO> list() {
        return kbMapper.listByUser(UserContext.getUserId()).stream().map(KbVO::from).toList();
    }

    public void delete(Long kbId) {
        verifyOwnership(kbId);
        for (KbDocument d : docMapper.listByKb(kbId)) {
            etlService.deleteByDoc(d.getId());
            docMapper.deleteById(d.getId());
        }
        kbMapper.deleteByIdAndUser(kbId, UserContext.getUserId());
    }

    public KbDocumentVO upload(Long kbId, MultipartFile file) {
        verifyOwnership(kbId);
        Long userId = UserContext.getUserId();
        String stored;
        try {
            stored = fileStorage.store(file.getOriginalFilename(), file.getInputStream());
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "文件读取失败");
        }
        KbDocument doc = new KbDocument();
        doc.setId(IdUtil.getSnowflakeNextId());
        doc.setKbId(kbId);
        doc.setFilename(file.getOriginalFilename());
        doc.setFilePath(stored);
        doc.setStatus("PARSING");
        docMapper.insert(doc);
        // 异步解析入库
        asyncIngest(doc.getId(), kbId, userId, doc.getFilename(), fileStorage.resolve(stored));
        return KbDocumentVO.from(docMapper.selectById(doc.getId()));
    }

    @Async
    public void asyncIngest(Long docId, Long kbId, Long userId, String filename, Path file) {
        try {
            int chunks = etlService.ingest(docId, kbId, userId, filename, file);
            docMapper.updateStatus(docId, "READY", chunks, null);
        } catch (Exception e) {
            log.error("文档解析失败 docId={}", docId, e);
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            docMapper.updateStatus(docId, "FAILED", null,
                    reason.length() > 500 ? reason.substring(0, 500) : reason);
        }
    }

    public List<KbDocumentVO> listDocuments(Long kbId) {
        verifyOwnership(kbId);
        return docMapper.listByKb(kbId).stream().map(KbDocumentVO::from).toList();
    }

    public void deleteDocument(Long kbId, Long docId) {
        verifyOwnership(kbId);
        KbDocument doc = docMapper.selectById(docId);
        if (doc == null || !doc.getKbId().equals(kbId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        etlService.deleteByDoc(docId);
        docMapper.deleteById(docId);
    }

    public List<SearchHitVO> search(Long kbId, KbSearchRequest req) {
        verifyOwnership(kbId);
        return retrievalService.search(kbId, UserContext.getUserId(), req.getQuery(),
                req.getTopK() == null ? 5 : req.getTopK()).stream()
                .map(h -> { SearchHitVO v = new SearchHitVO();
                    v.setContent(h.content()); v.setFilename(h.filename()); v.setScore(h.score()); return v; })
                .toList();
    }

    public KnowledgeBase verifyOwnership(Long kbId) {
        KnowledgeBase kb = kbMapper.selectById(kbId);
        if (kb == null || !kb.getUserId().equals(UserContext.getUserId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在或无权访问");
        }
        return kb;
    }
}
```

注：`@Async` 需在某 @Configuration 加 `@EnableAsync`（在 server 启动类或 config 加）。`@Async` 方法内 UserContext 不可用（异步线程），故 asyncIngest 已把 userId 等作为参数传入，不读 UserContext。✓

- [ ] **Step 5: 实现 KnowledgeBaseController + 启用 @Async**

`KnowledgeBaseController.java`：

```java
package com.intelligent.server.controller;

import com.intelligent.common.result.Result;
import com.intelligent.domain.dto.kb.*;
import com.intelligent.server.service.KnowledgeBaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeBaseController {

    private final KnowledgeBaseService kbService;

    @PostMapping
    public Result<KbVO> create(@RequestBody @Valid CreateKbRequest req) {
        return Result.ok(kbService.create(req));
    }

    @GetMapping
    public Result<List<KbVO>> list() {
        return Result.ok(kbService.list());
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        kbService.delete(id);
        return Result.ok();
    }

    @PostMapping("/{id}/documents")
    public Result<KbDocumentVO> upload(@PathVariable("id") Long id,
                                       @RequestParam("file") MultipartFile file) {
        return Result.ok(kbService.upload(id, file));
    }

    @GetMapping("/{id}/documents")
    public Result<List<KbDocumentVO>> listDocuments(@PathVariable("id") Long id) {
        return Result.ok(kbService.listDocuments(id));
    }

    @DeleteMapping("/{id}/documents/{docId}")
    public Result<Void> deleteDocument(@PathVariable("id") Long id, @PathVariable("docId") Long docId) {
        kbService.deleteDocument(id, docId);
        return Result.ok();
    }

    @PostMapping("/{id}/search")
    public Result<List<SearchHitVO>> search(@PathVariable("id") Long id,
                                            @RequestBody @Valid KbSearchRequest req) {
        return Result.ok(kbService.search(id, req));
    }
}
```

在 `IntelligentApplication` 或一个 config 加 `@EnableAsync`。提供 FileStorage bean（新建 `StorageConfig`）：

```java
package com.intelligent.server.config;

import com.intelligent.ai.rag.FileStorage;
import com.intelligent.ai.rag.LocalFileStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
public class StorageConfig {
    @Bean
    public FileStorage fileStorage(@Value("${app.storage.local-dir:./data/uploads}") String dir) {
        return new LocalFileStorage(dir);
    }
}
```

- [ ] **Step 6: 运行测试通过**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-server -am test -Dtest=KnowledgeBaseControllerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 2 测试通过（MySQL + Redis 容器 + Mock embedding；上传→异步 READY→检索命中；越权拦截）。

注：`@Async` + 测试上下文——若异步线程导致状态更新不可见，确认 asyncIngest 在独立线程执行且 docMapper 在该线程事务可见（无 @Transactional 隔离问题，独立 insert/update 自动提交）。awaitility 轮询给足 30s。

- [ ] **Step 7: Commit**

```bash
git add intelligent-server
git commit -m "feat: 知识库管理接口（CRUD/上传/异步ETL/检索）

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 9: RAG 聊天集成（chat/stream 支持 kbId）

**Files:**
- Modify: `intelligent-domain/.../dto/chat/ChatRequest.java`（加可选 kbId）
- Modify: `intelligent-ai-core/.../chat/ChatService.java`（kbId 存在时挂 QA advisor）
- Modify: `intelligent-server/.../controller/ChatController.java`（校验 kb 归属，传 kbId+userId）
- Test: `intelligent-ai-core/src/test/java/com/intelligent/ai/chat/ChatServiceRagTest.java`

设计：ChatRequest 加 `Long kbId`（可空）。ChatService.stream 增加重载/参数 `kbId`、`userId`：kbId != null 时，用 RagRetrievalService.buildKbAdvisor(kbId,userId) 得到 advisor，调用时 `.advisors(memoryParam, qaAdvisor)`。Controller 在 kbId 非空时先 `kbService.verifyOwnership(kbId)`，再把 kbId+userId 传入。

测试：扩展 ChatServiceTest 思路，用 mock ModelRouter + mock RagRetrievalService 验证 kbId 非空时 buildKbAdvisor 被调用且 advisor 挂载（用 ChatClient.create(mockModel) 不校验真实检索，仅验证编排）。

- [ ] **Step 1: ChatRequest 加 kbId**

在 `ChatRequest.java` 加字段：

```java
    private Long kbId;   // 可选：指定知识库做 RAG 检索增强
```

- [ ] **Step 2: 写失败测试 ChatServiceRagTest**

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
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceRagTest {

    @Mock ModelRouter modelRouter;
    @Mock MessageMapper messageMapper;
    @Mock RagRetrievalService ragRetrievalService;
    @Mock ChatModel chatModel;
    @Mock QuestionAnswerAdvisor qaAdvisor;

    @Test
    void buildsKbAdvisorWhenKbIdPresent() {
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("答"))))));
        ChatClient client = ChatClient.create(chatModel);
        when(modelRouter.route(any(), any())).thenReturn(client);
        when(ragRetrievalService.buildKbAdvisor(eq(50L), eq(100L))).thenReturn(qaAdvisor);

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        Flux<ServerSentEvent<String>> flux = service.stream("glm", "glm-5.1", 500L, "问题", 100L, 50L);
        flux.collectList().block();

        verify(ragRetrievalService).buildKbAdvisor(50L, 100L);
    }

    @Test
    void noKbAdvisorWhenKbIdNull() {
        when(chatModel.stream(any(org.springframework.ai.chat.prompt.Prompt.class)))
                .thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("答"))))));
        when(modelRouter.route(any(), any())).thenReturn(ChatClient.create(chatModel));

        ChatService service = new ChatService(modelRouter, messageMapper, ragRetrievalService);
        service.stream("glm", "glm-5.1", 501L, "问题", 100L, null).collectList().block();

        verify(ragRetrievalService, never()).buildKbAdvisor(any(), any());
    }
}
```

注：ChatService 构造函数将新增 RagRetrievalService 依赖，stream 签名变为 `stream(provider, model, conversationId, content, userId, kbId)`。已存在的 ChatServiceTest 调用需同步更新（构造与调用），其断言语义不变。

- [ ] **Step 3: 运行确认失败**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn -q -pl intelligent-ai-core -am test -Dtest=ChatServiceRagTest`

- [ ] **Step 4: 改 ChatService**

- 构造函数注入 `RagRetrievalService ragRetrievalService`。
- `stream(...)` 加 `Long userId, Long kbId` 参数（userId 在 phase 2a 移除过，现因 RAG 过滤需要重新加入；放在 content 之后）。
- 在 `Flux.defer` 内构造调用链时：

```java
var spec = modelRouter.route(provider, model).prompt().user(content)
        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(conversationId)));
if (kbId != null) {
    spec = spec.advisors(ragRetrievalService.buildKbAdvisor(kbId, userId));
}
Flux<ServerSentEvent<String>> body = spec.stream().chatResponse().mapNotNull(...);
```

注：ChatClient fluent API 的 `.advisors(Advisor...)` 与 `.advisors(Consumer)` 重载是否可链式叠加以实际 API 为准；若不可重复调用，合并为一次 `.advisors(consumer)` 内同时 param + 加 advisor。确保 kbId==null 时不调用 buildKbAdvisor。

- [ ] **Step 5: 改 ChatController 传 kbId + 校验归属**

```java
@PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public Flux<ServerSentEvent<String>> stream(@RequestBody @Valid ChatRequest req) {
    Long userId = UserContext.getUserId();
    conversationService.verifyOwnership(req.getConversationId());
    if (req.getKbId() != null) {
        knowledgeBaseService.verifyOwnership(req.getKbId());  // 注入 KnowledgeBaseService
    }
    return chatService.stream(req.getProvider(), req.getModel(),
            req.getConversationId(), req.getContent(), userId, req.getKbId());
}
```

ChatController 注入 `KnowledgeBaseService`。

- [ ] **Step 6: 更新既有 ChatServiceTest / ChatFlowTest 的调用签名**

- ChatServiceTest（phase 2a）：构造 `new ChatService(modelRouter, messageMapper, mock(RagRetrievalService.class))`，stream 调用加 `, null` （userId 任意、kbId=null）。保持原断言。
- ChatFlowTest（phase 2a）：完整上下文会注入真实 RagRetrievalService bean（需要 VectorStore bean → 测试上下文需 Redis 容器 + Mock embedding，或给 ChatFlowTest 也加 Redis 容器 + TestEmbedding override）。**简化**：ChatFlowTest 不传 kbId（已有用例不涉及 RAG），但启动完整上下文需要 VectorStore bean 装配成功。给 ChatFlowTest 补 Redis 容器 + `@DynamicPropertySource` + TestEmbedding `@Primary`（同 KnowledgeBaseControllerTest 模式）。

- [ ] **Step 7: 运行相关测试通过**

Run:
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
mvn -q -pl intelligent-ai-core -am test -Dtest='ChatServiceTest,ChatServiceRagTest'
mvn -q -pl intelligent-server -am test -Dtest='ChatFlowTest' -Dsurefire.failIfNoSpecifiedTests=false
```
Expected: 全绿。

- [ ] **Step 8: Commit**

```bash
git add intelligent-domain intelligent-ai-core intelligent-server
git commit -m "feat: 聊天集成 RAG 检索（kbId 可选）

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

### Task 10: 配置收尾、Milvus 手动验收、http 文件与全量验收

**Files:**
- Create: `http/kb.http`
- Verify: 全量测试 + 真实环境联调

- [ ] **Step 1: 全量测试**

Run: `export JAVA_HOME=$(/usr/libexec/java_home -v 17) && mvn clean test`
Expected: 全模块全绿。新增：ai-core（VectorStoreConfig 1 + LocalFileStorage 1 + DocumentEtl 1 + RagRetrieval 2 + ChatServiceRag 2 = 7，合计原 7 + 7 = 14）；server（KnowledgeBaseMapperTest 1 + KbDocumentMapperTest 1 + KnowledgeBaseControllerTest 2 = 4，合计原 26 + 4 = 30，且 ChatFlowTest 仍 3）。报告实际数。

- [ ] **Step 2: http/kb.http**

```
### 登录
POST http://localhost:8080/api/auth/login
Content-Type: application/json

{"username": "demo", "password": "demo123456"}

### 建知识库
POST http://localhost:8080/api/kb
Content-Type: application/json
Authorization: Bearer {{token}}

{"name": "测试知识库", "description": "RAG 测试"}

### 上传文档（需真实 DASHSCOPE_API_KEY 才能向量化成功）
POST http://localhost:8080/api/kb/{{kbId}}/documents
Authorization: Bearer {{token}}
Content-Type: multipart/form-data; boundary=----b

------b
Content-Disposition: form-data; name="file"; filename="note.txt"
Content-Type: text/plain

检索增强生成 RAG 是把外部知识注入大模型的技术。
------b--

### 文档列表（看 status）
GET http://localhost:8080/api/kb/{{kbId}}/documents
Authorization: Bearer {{token}}

### 检索调试
POST http://localhost:8080/api/kb/{{kbId}}/search
Content-Type: application/json
Authorization: Bearer {{token}}

{"query": "什么是 RAG", "topK": 5}

### RAG 问答（流式，content 走知识库检索）
POST http://localhost:8080/api/chat/stream
Content-Type: application/json
Authorization: Bearer {{token}}

{"conversationId": {{convId}}, "content": "根据知识库解释 RAG", "provider": "glm", "model": "glm-5.1", "kbId": {{kbId}}}
```

- [ ] **Step 3: Redis 默认链路真实验收**

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export DASHSCOPE_API_KEY=<真实key>   # 有则验真实向量化；无则文档状态会 FAILED（embedding 401），仍可验流程
docker compose up -d mysql redis-stack
mvn install -pl intelligent-common,intelligent-domain,intelligent-ai-core -DskipTests -q
mvn -f intelligent-server/pom.xml spring-boot:run > /tmp/p3.log 2>&1 &
# 等启动；按 http/kb.http 建库→传 txt→轮询 status→search。报告 status 与 search 结果。
# 验证 Redis 中有向量：docker exec intelligent-redis redis-cli FT._LIST
lsof -ti:8080 | xargs kill -9 2>/dev/null
```
报告：文档状态流转、检索是否命中、Redis 索引是否创建。

- [ ] **Step 4: Milvus 切换手动验收（双实现验证）**

```bash
docker compose up -d etcd minio milvus   # 起 Milvus 栈，等其就绪（~30s）
# 以 milvus profile 启动：覆盖 app.rag.vector-store.type=milvus
SPRING_APPLICATION_JSON='{"app":{"rag":{"vector-store":{"type":"milvus"}}}}' \
  mvn -f intelligent-server/pom.xml spring-boot:run > /tmp/p3-milvus.log 2>&1 &
# 验证启动无误（MilvusVectorStore bean 装配成功），建库→传文档→检索一次。
lsof -ti:8080 | xargs kill -9 2>/dev/null
```
报告：Milvus 装配是否成功、能否完成一次入库+检索（有 key 时）。若 Milvus 客户端 API 与实现有出入，记录并修正 VectorStoreConfig.milvusVectorStore。

- [ ] **Step 5: Commit（如有 http 文件等）**

```bash
git add http/kb.http
git commit -m "docs: RAG 知识库 http 验证集

Co-Authored-By: Claude Fable 5 <noreply@anthropic.com>"
```

---

## 自检记录

- **spec 覆盖**（阶段 3 后端 + 5.2 节）：知识库 CRUD（Task 8）、文档上传 PDF/Word/Markdown/TXT（Tika，Task 6）、切块 800/重叠（TokenTextSplitter，Task 6）、DashScope embedding（Task 4 配置）、写入 VectorStore + metadata kbId/docId/userId/filename（Task 6）、异步 PARSING→READY/FAILED（Task 8）、检索 topK=5 + 阈值 + kbId/userId 过滤（Task 7）、引用来源（SearchHitVO 带 filename，Task 7/8）、可插拔 redis|milvus（Task 4）、POST /kb/{id}/search 调试接口（Task 8）、RAG 聊天 kbId（Task 9）、第 7 节 kb 接口全实现。
- **本阶段不含**（推迟）：前端知识库页（3b）、文档重新解析按钮（FAILED 重试，可后续）、引用在流式回答中的结构化展示（QuestionAnswerAdvisor 默认把上下文注入 prompt，来源展示靠 /search 调试接口，前端 3b 再做）。
- **测试策略**：纯逻辑/ETL/检索用 Testcontainers Redis Stack + Mock EmbeddingModel（固定向量，零真实 API）；Mapper 用 Testcontainers MySQL；Controller 全链路用 MySQL+Redis 容器 + Mock embedding；Milvus 与真实 embedding 用 @手动 http 验收。符合 spec 第 9 节。
- **双实现**：VectorStore 接口 + @ConditionalOnProperty 切换；Redis 自动测试，Milvus 配置完整 + docker + 手动验收（Task 10 Step 4）。
- **安全**：所有 kb/文档/检索操作经 verifyOwnership 按 userId 隔离；向量检索按 kbId+userId 双重 filter；RAG 聊天前 Controller 校验 kb 归属。
- **API 风险**：Spring AI RAG 具体坐标/包路径/builder 签名标注「以本机 jar 为准调整、不改断言语义」；Task 1 探针先验证关键类。spring-ai-alibaba DashScope 坐标与配置键以实际为准。
- **执行顺序**：Task 8 依赖 Task 4(VectorStore)/5(FileStorage)/6(ETL)/7(检索) 与其 application.yml 配置；Task 9 改动 ChatService 签名需同步更新 phase 2a 的 ChatServiceTest/ChatFlowTest（已在 Task 9 Step 6 说明）。
- **类型一致性**：metadata 值统一字符串（kbId/docId/userId 用 String.valueOf）以匹配 tag 过滤 `== '...'`；DocumentEtlService.ingest / RagRetrievalService.search / buildKbAdvisor / ChatService.stream(provider,model,conversationId,content,userId,kbId) 签名在测试与实现一致；verifyOwnership 命名与 phase 2a ConversationService 一致。
```
