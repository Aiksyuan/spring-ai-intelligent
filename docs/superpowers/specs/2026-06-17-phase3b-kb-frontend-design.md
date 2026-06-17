# 阶段 3b：知识库管理前端 设计文档

**日期：** 2026-06-17
**对应后端：** 阶段 3a（`/api/kb` 系列接口，已合入 main）

---

## 目标

在现有 Vue 3 + Element Plus 聊天前端上增加：
1. 知识库管理页（CRUD、文档上传、状态轮询）
2. 聊天时可挂载知识库做 RAG 增强

不引入新的 UI 框架或路由方案，复用现有 `axios` 客户端、Pinia store、Element Plus 组件。

---

## 决策摘要

| 问题 | 决策 |
|------|------|
| 整合方式 | 独立 `/kb` 页面，左侧导航入口 |
| KB 页结构 | 两级路由：`/kb`（列表）→ `/kb/:id`（文档） |
| 聊天选 KB | 输入框右侧 📚 图标 + Popover |
| KB 选择粒度 | 会话维度（切换会话自动清空） |

---

## 文件结构

```
intelligent-web-ui/src/
├── api/
│   └── kb.js                    # KB CRUD + 文档上传/删除
├── stores/
│   └── conversation.js          # 新增 currentKbId 字段（原有文件修改）
├── views/
│   ├── KbListView.vue           # /kb — 知识库列表
│   └── KbDetailView.vue         # /kb/:id — 文档管理
└── components/
    └── KbSelector.vue           # 📚 Popover 选择器，嵌入 MessageInput
```

测试文件：
```
intelligent-web-ui/test/
└── kb-store.test.js             # currentKbId 的状态管理测试
```

---

## 路由

`src/router/index.js` 新增：

```js
{ path: '/kb',     name: 'kb',        component: () => import('../views/KbListView.vue') },
{ path: '/kb/:id', name: 'kb-detail', component: () => import('../views/KbDetailView.vue') },
```

路由守卫复用现有逻辑（未登录跳 `/login`，已登录访问 `/login` 跳 `/chat`）。

---

## 导航入口

`ConversationList.vue` 底部加固定入口，与会话列表用分隔线隔开：

```
[会话列表...]
──────────────
📚 知识库        ← router-link to="/kb"
```

样式：灰色小字，hover 变蓝，与现有"退出"风格一致。

---

## API 层（`src/api/kb.js`）

```js
// 知识库 CRUD
createKb(name, description)         // POST /api/kb
listKbs()                           // GET  /api/kb
deleteKb(kbId)                      // DELETE /api/kb/:id

// 文档管理
uploadDocument(kbId, file)          // POST /api/kb/:id/documents (multipart)
listDocuments(kbId)                 // GET  /api/kb/:id/documents
deleteDocument(kbId, docId)         // DELETE /api/kb/:id/documents/:docId
```

全部走现有 `axios` 实例（带 token 拦截器），`unwrapResult` 解包 `{code, data}`。

---

## Store（修改 `src/stores/conversation.js`）

`currentKbId` 放在 conversation store 而非独立 kb store，因为它是会话维度的状态：

```js
state: () => ({
  // ... 现有字段 ...
  currentKbId: null,   // 当前会话挂载的知识库 ID，null = 纯对话
}),
actions: {
  select(id) {
    // ... 现有逻辑 ...
    this.currentKbId = null;   // 切换会话清空 KB 选择
  },
  setKb(kbId) {
    this.currentKbId = kbId;
  },
}
```

---

## KbListView（`/kb`）

**布局：** 全页，顶部"知识库"标题 + 右侧"新建"按钮，下方卡片网格（每行 3 个）。

**卡片内容：** 知识库名称、描述（超长截断）、更新时间，右上角删除图标。

**新建：** `el-dialog` 弹窗，填写名称（必填）和描述（选填），提交后刷新列表。

**删除：** `el-popconfirm` 二次确认，删除成功后从列表移除。

**空状态：** 无 KB 时显示引导文案"还没有知识库，点击新建开始"。

**`KbVO` 字段：** `{ id, name, description, updatedTime }` — 后端不返回文档数，不展示。

---

## KbDetailView（`/kb/:id`）

**顶部：** 面包屑"知识库 / {name}"，右侧"上传文档"按钮。KB 名称通过 `onMounted` 时调用 `listKbs()` 并按 `route.params.id` 匹配获取（后端无单条查询接口，`listKbs()` 已缓存在 `KbSelector` 场景下多次调用开销低）。

**文档表格列：**

| 列 | 说明 |
|----|------|
| 文件名 | 左对齐 |
| 状态 | PARSING（蓝色转圈）/ READY（绿色）/ FAILED（红色 + tooltip 显示 failReason） |
| Chunk 数 | READY 时显示数字，其余为 `-` |
| 上传时间 | 格式 `YYYY-MM-DD HH:mm` |
| 操作 | 删除按钮（`el-popconfirm` 确认） |

**上传：** `el-upload` 触发，单文件，`accept` 限 `.pdf,.doc,.docx,.txt,.md`，`≤20MB`（前端提示，后端也校验）。上传成功后刷新列表。

**PARSING 轮询：**
- 有任何文档处于 PARSING 状态时，每 3 秒轮询一次 `listDocuments`
- 最多轮询 100 次（约 5 分钟）后停止；若仍有 PARSING，状态徽章改为"超时，请刷新页面"
- `onUnmounted` 清除定时器，防止内存泄漏

**空状态：** 无文档时显示"还没有文档，点击上传开始"。

---

## KbSelector（聊天 RAG 选择器）

**嵌入位置：** `MessageInput.vue` 输入框右侧，发送按钮左边。

**交互：**
1. 点击 📚 图标，弹出 `el-popover`
2. Popover 内：KB 列表 radio 选择（`el-radio-group`）
3. 只展示有 READY 文档的 KB；没有 READY 文档的 KB 灰色显示 + 提示"暂无可用文档"（disabled，不可选）
4. 底部"前往管理" router-link 跳 `/kb`
5. 选中后图标变蓝，旁边显示 KB 名称（最长 8 字截断 + `…`）
6. 再次点击或点"清除"取消选择（图标恢复灰色）

**数据：** `KbSelector` 挂载时调用 `listKbs()` 加载列表；选中/取消调用 `store.setKb(kbId)`。

**发送集成（`ChatView.vue`）：**
```js
streamChat(
  { conversationId, content, provider, model, kbId: store.currentKbId ?? undefined },
  handlers
)
```
`kbId` 为 undefined 时后端走纯对话，无需额外判断。

---

## 测试

**`test/kb-store.test.js`（Vitest）：**
- `setKb(id)` → `currentKbId` 变为 id
- `select(newId)` → `currentKbId` 重置为 null
- `select()` 时消息清空，`currentKbId` 也清空

其余 UI 逻辑通过浏览器手动验收（上传→轮询→READY→发消息带 kbId）。

---

## 不在本阶段

- 检索调试接口（`/kb/:id/search`）在前端暴露（后端已有，但前端不展示）
- 文档重新解析（FAILED 重试）
- KB 重命名
- 批量上传多文件

---

## 交付清单

- [ ] `src/api/kb.js`
- [ ] `src/stores/conversation.js` 修改（currentKbId）
- [ ] `src/router/index.js` 修改（新增两条路由）
- [ ] `src/components/ConversationList.vue` 修改（底部导航入口）
- [ ] `src/views/KbListView.vue`
- [ ] `src/views/KbDetailView.vue`
- [ ] `src/components/KbSelector.vue`
- [ ] `src/components/MessageInput.vue` 修改（嵌入 KbSelector）
- [ ] `src/views/ChatView.vue` 修改（传 kbId 给 streamChat）
- [ ] `test/kb-store.test.js`
- [ ] `npm run test` 全绿
- [ ] 浏览器手动验收
