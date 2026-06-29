# 会话重命名（前端 UI）设计

## 背景

后端重命名能力已完整存在：

- `PUT /api/conversations/{id}`（`ConversationController.rename`）
- `ConversationService.rename(id, title)` → `ConversationMapper.rename`（带 user 归属校验）
- 前端 `conversation` store 已有 `rename(id, title)` action
- 前端 `api/conversation.js` 已有 `renameConversation`

唯一缺失：`ConversationList.vue` 没有触发重命名的 UI 入口，只有删除图标。

## 目标

在会话列表项上提供重命名入口，复用全部已有后端与 store 逻辑。

## 方案（B：hover 显示编辑图标）

会话项 hover 时，在删除图标左侧出现一个铅笔图标，点击弹出输入框修改标题。与现有删除图标的 hover 显隐模式完全对称。

## 改动

仅 `intelligent-web-ui/src/components/ConversationList.vue` 与 `views/ChatView.vue`。

### ConversationList.vue

- 引入 `Edit` 图标（`@element-plus/icons-vue`）
- 在 `.del` 图标左侧加 `.edit` 图标，复用相同 hover 显隐 CSS
- 点击铅笔（`@click.stop`）调用本地方法 `onRename(c)`，用 `ElMessageBox.prompt` 预填 `c.title`
  - `inputValue` = 当前标题
  - `inputValidator`：去空格后非空，否则提示
- 确认后若新标题与原标题不同，则 `emit('rename', { id, title })`；相同或取消则不触发
- 新增 emit 声明 `rename`

### ChatView.vue

- `<ConversationList>` 增加 `@rename="onRename"`
- 新增 `onRename({ id, title })` → `await store.rename(id, title)`，失败 `ElMessage.error`

## 不做

- 不改后端、不改 store、不改 API（已全部就绪）
- 不做内联编辑（方案 A）、不做右键菜单（方案 C）
- 不加新的标题长度前端校验（后端 `RenameConversationRequest` 已有约束，超长由后端报错兜底）

## 测试

前端为主：手动验证 hover 出现铅笔、点击弹框、改名后列表标题更新、空标题被拦截。无需新增自动化测试（纯 UI 交互，现有 store 逻辑已被覆盖）。
