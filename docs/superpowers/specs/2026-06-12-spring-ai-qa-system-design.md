# Spring AI 智能问答系统设计文档

日期：2026-06-12
状态：已确认

## 1. 项目目标

基于 Spring AI 构建一个功能完整的智能问答系统，覆盖主流 AI 应用能力（多模型、RAG、Function Calling、MCP、多模态），代码达到"生产基本形态"（鉴权、隔离、异常处理、测试），同时作为 Spring AI 学习项目。

## 2. 技术栈基线

| 项 | 选型 |
|---|---|
| JDK / Boot | Java 17、Spring Boot 3.5.x |
| AI 框架 | Spring AI 1.1.x（BOM 管理）+ Spring AI Alibaba 1.1.x（仅 DashScope starter） |
| ORM | MyBatis |
| 数据 | MySQL 8（业务数据）、Redis Stack（向量默认实现 + 缓存）、Milvus（可选切换） |
| 文档解析 | Apache Tika |
| 工具库 | Hutool、Lombok |
| 前端 | Vue 3 + Vite + Element Plus + @microsoft/fetch-event-source |

## 3. 模块划分（Maven 多模块）

```
spring-ai-intelligent/
├── intelligent-common      # 统一返回 Result<T>、业务异常、错误码、JWT/上下文工具，无 Spring AI 依赖
├── intelligent-domain      # 实体、MyBatis Mapper、DTO/VO
├── intelligent-ai-core     # AI 能力层（无 Controller）
│   ├── model    # 多 Provider 装配 + ModelRouter
│   ├── memory   # MySQLChatMemoryRepository
│   ├── rag      # 文档 ETL、检索 Advisor
│   ├── tool     # @Tool 示例工具 + ToolRegistry
│   ├── mcp      # MCP Client 配置
│   ├── guard    # 敏感词过滤
│   └── audit    # Token 用量统计
├── intelligent-mcp-server  # 自建演示 MCP Server（SSE 方式，提供数据库查询工具）
├── intelligent-server      # Controller、SSE、Spring Security + JWT、全局异常、启动类
└── intelligent-web-ui      # Vue 3 前端（独立 npm 工程）
```

依赖方向（单向，禁止反向）：
`server → ai-core → domain → common`，`server → domain`。

## 4. 模型层设计（多模型可切换）

### 4.1 Provider 接入

| Provider | 接入方式 | 默认模型 |
|---|---|---|
| 智谱 GLM | OpenAI 兼容（base-url: `https://open.bigmodel.cn/api/paas/v4`） | glm-5.1 |
| MiniMax | OpenAI 兼容（base-url: `https://api.minimaxi.com/v1`） | minimax-3 |
| DashScope | spring-ai-alibaba starter | qwen-plus；多模态 qwen-vl；embedding text-embedding-v3 |
| Ollama | spring-ai 官方 ollama starter | 本地任意模型 |

### 4.2 实现要点

- 不依赖 spring-ai openai 自动装配（只支持单实例）。yaml 中定义 provider 列表（name、base-url、api-key、models、能力标记 vision/tools），启动时 `ModelProviderRegistry` 遍历构建多个 `OpenAiChatModel` 实例。
- `ModelRouter` 按请求参数（provider + model）路由到对应 ChatClient。
- 模型名纯配置，新增 OpenAI 兼容厂商或新模型只改 yaml。
- 前端模型下拉框从 `GET /api/models` 动态获取（含是否支持视觉/工具标记）。

## 5. 核心功能设计

### 5.1 对话与记忆

- 数据模型：user 1:N conversation 1:N message（role: user/assistant/system）。
- 记忆（双存储）：记忆窗口用 Spring AI 官方 `JdbcChatMemoryRepository`（starter 自动建 `SPRING_AI_CHAT_MEMORY` 表并管理滚动窗口），`MessageWindowChatMemory` 窗口默认 20 条，经 `MessageChatMemoryAdvisor` 挂入 ChatClient，conversationId 为记忆 key；`t_message` 表由 ChatService 独立写入全量业务记录（用于会话历史展示）。选用双存储而非自定义 Repository 复用单表，因为 `MessageWindowChatMemory.add()` 会把裁剪后的窗口整体 saveAll 回 Repository（JDBC 实现先删后插），单表复用会导致业务历史被截断到最近 20 条。两份存储各自语义清晰、互不干扰。
- 流式：Controller 返回 `Flux<ServerSentEvent<String>>`，事件类型：
  - `message`：增量内容
  - `tool`：工具调用提示（前端展示"正在调用 xx 工具"）
  - `error`：流中错误（可读消息）
  - `done`：携带 tokenUsage 和 messageId
- 流结束 `doOnComplete` 落库 assistant 消息。
- 会话管理：列表、新建、重命名（首条消息后模型自动生成标题）、软删。

### 5.2 RAG 知识库

- 模型：用户 1:N 知识库（kb），kb 1:N 文档。问答时可指定 kbId 检索，不指定则纯模型回答。
- ETL：上传（PDF/Word/Markdown/TXT）→ Tika 解析 → `TokenTextSplitter`（800 token / 重叠 100）→ DashScope embedding → 写入 VectorStore，metadata：kbId、docId、userId、filename。
- 异步处理：上传立即返回，线程池异步解析，文档状态 `PARSING → READY / FAILED`，前端轮询。
- 检索：`QuestionAnswerAdvisor` + FilterExpression（kbId + userId 过滤），topK=5，相似度 < 0.5 不注入。回答携带引用来源（文档名 + 片段）。
- 可插拔：`spring.ai.vectorstore.type=redis|milvus` 条件装配，业务只依赖 `VectorStore` 接口。
- 提供 `POST /kb/{id}/search` 纯检索调试接口。

### 5.3 Function Calling

三个示例工具（覆盖三种形态），`@Tool` / `@ToolParam` 注解，`ToolRegistry` 集中提供，前端可开关：

1. `DateTimeTools` —— 无参纯本地
2. `WeatherTool` —— 调外部 HTTP API
3. `UserDataTool` —— 查 MySQL，演示带用户权限上下文的工具

### 5.4 MCP 集成

- Client 侧：接入官方 `filesystem` server（stdio）+ 自建 server（SSE）。
- Server 侧：`intelligent-mcp-server` 模块，提供数据库查询工具，演示 MCP Server 开发。
- MCP 工具与本地 @Tool 统一汇入 ChatClient。

### 5.5 多模态

- 聊天支持贴图：前端上传 → `POST /files/image` → 后端转 `Media` 注入 UserMessage → 路由到视觉模型（qwen-vl / GLM / MiniMax 视觉模型，统一 OpenAI image content 格式）。
- 图片存储：`FileStorage` 接口，默认本地磁盘实现（路径配置化），生产可换 OSS。

### 5.6 辅助能力

- **敏感词**：Hutool DFA，词库存 MySQL 可管理。输入命中直接拒答；输出侧完整回复事后检查并标记。
- **Prompt 模板**：prompt_template 表 + CRUD，聊天时可选模板作 system prompt，支持变量占位。
- **Token 统计**：每次调用从 `ChatResponse.getMetadata().getUsage()` 取用量，异步落 token_usage 表，提供按用户/模型/日期统计接口，前端图表展示。

## 6. 数据库设计（MySQL 8 张表）

| 表 | 关键字段 | 说明 |
|---|---|---|
| `t_user` | id, username, password(BCrypt), nickname, status | 用户 |
| `t_conversation` | id, user_id, title, model_provider, model_name, deleted | 会话 |
| `t_message` | id, conversation_id, role, content, media_url, token_usage(json), interrupted | 消息，兼作 ChatMemory 存储 |
| `t_knowledge_base` | id, user_id, name, description | 知识库 |
| `t_kb_document` | id, kb_id, filename, file_path, status, chunk_count, fail_reason | 文档 |
| `t_prompt_template` | id, user_id(null=系统内置), name, content, variables(json) | Prompt 模板 |
| `t_sensitive_word` | id, word, enabled | 敏感词 |
| `t_token_usage` | id, user_id, conversation_id, provider, model, prompt_tokens, completion_tokens, created_time | 用量流水 |

约定：所有表带 created_time / updated_time；主键雪花 ID；向量数据存 Redis Stack / Milvus，不建 MySQL 表。

## 7. API 设计

统一前缀 `/api`，返回 `Result<T>`，除 auth 外全部需 JWT。

```
auth:      POST /auth/register | POST /auth/login | GET /auth/me
models:    GET  /models
chat:      POST /chat/stream        # SSE 流式问答（核心接口）
           body: { conversationId, content, provider, model,
                   kbId?, templateId?, enableTools?, mcpEnabled?, images?[] }
conv:      GET /conversations | POST /conversations | PUT /conversations/{id}
           DELETE /conversations/{id} | GET /conversations/{id}/messages
kb:        GET/POST/DELETE /kb | POST /kb/{id}/documents(multipart)
           GET /kb/{id}/documents | DELETE /kb/{id}/documents/{docId}
           POST /kb/{id}/search
template:  GET/POST/PUT/DELETE /templates
file:      POST /files/image
stats:     GET /stats/tokens?groupBy=model|day
admin:     GET/POST/DELETE /sensitive-words
```

鉴权：Spring Security 无状态 + JWT 过滤器，token 走 Header；SSE 用 fetch-event-source 携带 Header，不开 query 传 token。所有资源按 userId 强制隔离，Service 层校验归属。

## 8. 错误处理

- 普通接口：全局 `@RestControllerAdvice`，业务异常返回错误码 + 中文消息。
- SSE 中途错误：发送 `error` 事件后正常结束流；已生成的半截内容落库并标记 `interrupted`。
- 模型调用：429/超时有限重试（显式配置 Spring AI retry）；单 provider 故障不影响其他 provider。
- 文档处理失败：状态置 FAILED 记录 fail_reason，支持重新解析。

## 9. 测试策略

- 单测：敏感词过滤、文本切分、ModelRouter 路由、JWT 工具（JUnit 5 + Mockito，无外部依赖）。
- 集成：Mapper 用 Testcontainers MySQL；RAG 链路用 Testcontainers Redis Stack + Mock EmbeddingModel（固定向量）。
- 真实模型端到端：`@Disabled` 手动测试类 + `http/` 目录 .http 请求文件，不进 CI。

## 10. 实现阶段划分

每阶段可独立运行验收：

1. **骨架 + 用户体系**：多模块搭建、MySQL/MyBatis、JWT 登录、统一返回与异常。
2. **多模型对话**：ModelProviderRegistry、ModelRouter、SSE 流式、会话与消息管理、MySQL ChatMemory；前端聊天主界面。
3. **RAG 知识库**：ETL、可插拔 VectorStore、检索 Advisor、引用来源；前端知识库页。
4. **Tool + MCP**：三个示例工具、MCP Client、intelligent-mcp-server 模块。
5. **多模态 + 辅助**：图片理解、敏感词、Prompt 模板、Token 统计；前端收尾。
