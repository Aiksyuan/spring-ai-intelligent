# 反馈层设计：消息点赞 / 踩

## 背景

当前系统无任何用户反馈机制，无法收集回答质量数据。本方案在消息级别增加点赞/踩功能，反馈状态持久化，进入会话时回显。

## 范围

- 粒度：消息级（每条 assistant 消息）
- 操作：点赞 / 踩，二选一，可撤销（点同值取消）
- 回显：加载消息历史时带出当前用户的反馈状态

不包含：文字备注、会话级评分、管理后台统计视图。

## 数据层

### 新增表 `t_message_feedback`

```sql
CREATE TABLE t_message_feedback (
    id           BIGINT   NOT NULL PRIMARY KEY         COMMENT '主键，雪花 ID',
    message_id   BIGINT   NOT NULL                     COMMENT '关联消息 ID',
    user_id      BIGINT   NOT NULL                     COMMENT '反馈用户 ID',
    value        TINYINT  NOT NULL                     COMMENT '1=赞，-1=踩',
    created_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP                             COMMENT '创建时间',
    updated_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_message_user (message_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息反馈';
```

唯一键 `(message_id, user_id)` 保证每人每条消息只有一条反馈记录。

### MessageVO 变更

`intelligent-domain` 的 `MessageVO` 增加 `Integer feedback` 字段（null=无，1=赞，-1=踩），由消息列表查询时按当前 userId LEFT JOIN 回填。

## 后端

### 新增文件

| 文件 | 说明 |
|---|---|
| `FeedbackRequest`（DTO） | `value` 字段，校验必须为 1 或 -1 |
| `MessageFeedback`（Entity） | 映射 `t_message_feedback` |
| `MessageFeedbackMapper` | `upsert` / `delete` / `selectByMessageAndUser` |
| `MessageService` | 反馈逻辑：同值撤销、异值覆盖、消息归属校验 |
| `MessageController` | `POST /api/messages/{id}/feedback` |

### 改动文件

| 文件 | 改动 |
|---|---|
| `MessageVO` | 增加 `Integer feedback` |
| `MessageMapper` | 新增 `listByConversationWithFeedback(conversationId, userId)`，LEFT JOIN `t_message_feedback` |
| `ConversationService.messages()` | 改调新 mapper 方法，传入当前 userId |

### 接口逻辑

`POST /api/messages/{id}/feedback` body `{"value": 1|-1}`：

1. 校验消息存在且归属当前用户的会话（复用 `ConversationService.verifyOwnership`）
2. 查 `t_message_feedback` 是否已有记录
   - 无记录 → INSERT
   - 有记录，value 相同 → DELETE（撤销）
   - 有记录，value 不同 → UPDATE
3. 返回 `Result.ok()`

## 前端

### 改动文件

| 文件 | 改动 |
|---|---|
| `api/chat.js` | 新增 `submitFeedback(messageId, value)` → `POST /api/messages/{messageId}/feedback` |
| `MessageList.vue` | assistant 消息底部加 👍 👎，根据 `message.feedback` 高亮，点击后本地更新状态 |

### 交互细节

- 只对 `role === 'assistant'` 的消息显示按钮
- streaming 过程中按钮禁用（`store.streaming && message 是最后一条`）
- 点击后乐观更新本地 `message.feedback`，接口失败时回滚并提示错误
- 点同值 → 本地置 null（撤销）；点异值 → 本地更新为新值

## 不做

- 文字备注 / 踩的原因选项
- 管理后台反馈统计
- 基于反馈的模型微调回流
