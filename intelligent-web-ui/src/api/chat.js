import { fetchEventSource } from '@microsoft/fetch-event-source';
import { dispatchSseEvent } from '../utils/sse.js';
import { buildAuthHeader } from './client.js';
import client from './client.js';

/**
 * 发起流式问答。handlers: { onMessage, onDone, onError }
 * 返回 AbortController，调用方可中止。
 */
export function streamChat(req, handlers) {
  const controller = new AbortController();
  // 复用 client.js 的鉴权头构造（SSE 不走 axios 拦截器，但 token 来源/key 与之统一）
  fetchEventSource('/api/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...buildAuthHeader(),
    },
    body: JSON.stringify(req),
    signal: controller.signal,
    openWhenHidden: true,
    onmessage(ev) {
      // 后端事件总带显式 event 名（message/done/error）；无名数据行（如 keepalive）忽略
      if (!ev.event) {
        return;
      }
      dispatchSseEvent({ event: ev.event, data: ev.data }, handlers);
    },
    onerror(err) {
      handlers.onError?.(err?.message || '连接中断');
      throw err; // 抛出以停止 fetch-event-source 自动重试
    },
  }).catch(() => {
    // onerror 已通知 UI；这里吞掉 fetchEventSource 抛出的拒绝，避免未处理的 Promise rejection
  });
  return controller;
}

/**
 * 提交消息反馈。value=1 点赞，value=-1 踩，同值再次调用撤销。
 */
export function submitFeedback(messageId, value) {
  return client.post(`/messages/${messageId}/feedback`, { value });
}
