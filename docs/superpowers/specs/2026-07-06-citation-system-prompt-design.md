# 引用溯源 + System Prompt 配置 Design

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 为全局 system prompt 提供用户级配置入口；RAG 场景下让模型用 [1][2] 内联引用来源，并在消息下方展示脚注。

**Architecture:** System prompt 存 `t_user.system_prompt`，每次 stream 请求从 DB 取出后通过 `.system()` 注入。引用溯源替换原有 `QuestionAnswerAdvisor`，改为手动调 `RagRetrievalService.search()`，用完整 chunk 构造 citation 系统消息，同时把截断 excerpt 存入 `t_message.sources_json`，`done` 事件携带 sources 数组返给前端。

**Tech Stack:** Spring Boot 3 / MyBatis / Spring AI 1.1 / Vue 3 + Pinia + Element Plus

---

## 一、数据模型

### 1.1 `t_user` 新增列

```sql
ALTER TABLE t_user
    ADD COLUMN system_prompt TEXT NULL COMMENT '全局 system prompt，为空则不注入';
```

### 1.2 `t_message` 新增列

```sql
ALTER TABLE t_message
    ADD COLUMN sources_json TEXT NULL COMMENT 'RAG 引用来源 JSON，格式见下';
```

`sources_json` 格式（仅 RAG 且有结果时写入）：

```json
[
  {"index": 1, "filename": "合同模板.pdf", "excerpt": "第一条甲方应在签署后...（前200字）"},
  {"index": 2, "filename": "法规汇编.docx", "excerpt": "根据《民法典》第XXX条...（前200字）"}
]
```

---

## 二、后端

### 2.1 User 实体与 Mapper

**`User.java`** 加字段：
```java
private String systemPrompt;
```

**`UserMapper.java`** 加两个方法：
```java
@Select("SELECT * FROM t_user WHERE id = #{id}")
User selectById(Long id);

@Update("UPDATE t_user SET system_prompt = #{systemPrompt} WHERE id = #{id}")
int updateSystemPrompt(@Param("id") Long id, @Param("systemPrompt") String systemPrompt);
```

### 2.2 UserSettingsController

```
GET  /api/user/settings  → { "systemPrompt": "..." }
PUT  /api/user/settings  body: { "systemPrompt": "..." }  → Result<Void>
```

`systemPrompt` 前端限制 2000 字，后端不做额外校验（TEXT 足够）。

**DTO：**
```java
@Data
public class UserSettingsRequest {
    private String systemPrompt;  // 可为 null 或空串（清空）
}
```

### 2.3 MessageVO 引用来源字段

**`MessageVO.java`** 加内部类和字段：

```java
@Data
public static class Source {
    private int index;
    private String filename;
    private String excerpt;
}

@JsonIgnore
private String sourcesJson;   // MyBatis 映射此字段（underscore→camelCase）

@JsonProperty("sources")
public List<Source> getSources() {
    if (sourcesJson == null) return null;
    try {
        return new ObjectMapper().readValue(sourcesJson,
                new TypeReference<List<Source>>() {});
    } catch (Exception e) {
        return null;
    }
}
```

MyBatis 的 `SELECT m.*` 自动把 `sources_json` 映射到 `sourcesJson`，Jackson 序列化时调 getter 输出 `sources`。

### 2.4 ChatService 变更

**方法签名扩展：**
```java
public Flux<ServerSentEvent<String>> stream(
        String provider, String model,
        Long conversationId, String content,
        Long userId, Long kbId,
        String systemPrompt)          // 新增，可为 null
```

**RAG 分支替换 QuestionAnswerAdvisor：**

```
kbId != null
  → search(kbId, userId, content, topK)
  → 结果为空 → sources = null，不注入 citation prompt
  → 结果非空 → 构造 citationSystemMsg（完整 chunk 内容）
              → combinedSystem = userSystemPrompt + "\n\n" + citationSystemMsg（或单独一个）
              → spec.system(combinedSystem)
              → sources = 截断 excerpt 列表（前200字）
kbId == null
  → userSystemPrompt 非空 → spec.system(userSystemPrompt)
  → sources = null
```

**Citation 系统消息模板：**
```
以下是检索到的参考资料，请根据其内容回答用户问题，并在回答中用 [1]、[2] 等标注引用来源编号。若资料中无相关信息，请直接说明。

[1] 文件名：{filename}
内容：{fullContent}

[2] 文件名：{filename}
内容：{fullContent}
```

**`insertAssistant()` 扩展：**
```java
private void insertAssistant(long id, Long convId, String content,
                              String usage, boolean interrupted, String sourcesJson)
```
`sourcesJson` 为序列化后的 JSON 字符串，无来源时传 null。

**`done` 事件 JSON 扩展：**
```json
{
  "messageId": "...",
  "usage": {...},
  "sources": [{"index":1,"filename":"...","excerpt":"..."}]
}
```
无来源时 `"sources": null`（或省略）。`doneJson()` 方法接收 sources 参数。

### 2.5 ChatController 变更

每次 stream 请求额外查当前用户 system_prompt：
```java
User user = userService.getById(userId);
String systemPrompt = user != null ? user.getSystemPrompt() : null;
return chatService.stream(..., systemPrompt);
```

---

## 三、前端

### 3.1 新增 `/settings` 路由

**`SettingsView.vue`**：
- `<el-input type="textarea" :maxlength="2000" show-word-limit>` 输入 system prompt
- "保存"按钮 → `PUT /api/user/settings`
- 进入页面时 `GET /api/user/settings` 初始化

**`stores/auth.js`** 加两个 action：
```js
async loadSettings() { /* GET /api/user/settings → this.systemPrompt */ }
async saveSettings(systemPrompt) { /* PUT /api/user/settings */ }
```

**路由配置** (`router/index.js`) 加：
```js
{ path: '/settings', component: SettingsView, meta: { requiresAuth: true } }
```

**侧边栏入口**：`ConversationList.vue` 底部加"⚙ 设置"链接（`<router-link to="/settings">`）。

### 3.2 引用脚注渲染

**`stores/conversation.js`** `onDone` 时把 `data.sources` 写入对应消息：
- `replaceLastAssistantId(data.messageId)` 时同步设置 `msg.sources = data.sources ?? null`

**`MessageList.vue`** assistant 消息有 `sources` 时，在内容下方渲染脚注块：
```
参考来源 ▼
[1] 合同模板.pdf：第一条甲方应在签署后...
[2] 法规汇编.docx：根据《民法典》第XXX条...
```
默认折叠（`<el-collapse>`），点击展开。

### 3.3 settings API

**`api/user.js`**（新文件）：
```js
export const getSettings = () => client.get('/user/settings')
export const saveSettings = (systemPrompt) => client.put('/user/settings', { systemPrompt })
```

---

## 四、测试

- **UserMapper**：`updateSystemPrompt` + `selectById`（Testcontainers）
- **ChatService**：mock `RagRetrievalService.search()` 返回空列表 → sources null；返回非空 → citation prompt 拼接正确，sources_json 写入
- **UserSettingsController**：`GET` 返回当前用户 system_prompt；`PUT` 更新并查询验证（Testcontainers）

---

## 五、数据库迁移

Init SQL 文件追加（Docker 首次启动自动执行，已运行的需手动执行 ALTER）：
```
docker/mysql/init/05-citation-system-prompt-schema.sql
intelligent-server/src/test/resources/sql/schema.sql  （追加两条 ALTER）
```
