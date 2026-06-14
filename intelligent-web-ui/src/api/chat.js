import { fetchEventSource } from '@microsoft/fetch-event-source';
import { dispatchSseEvent } from '../utils/sse.js';

/**
 * 发起流式问答。handlers: { onMessage, onDone, onError }
 * 返回 AbortController，调用方可中止。
 */
export function streamChat(req, handlers) {
  const controller = new AbortController();
  const token = localStorage.getItem('token');
  fetchEventSource('/api/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(req),
    signal: controller.signal,
    openWhenHidden: true,
    onmessage(ev) {
      dispatchSseEvent({ event: ev.event || 'message', data: ev.data }, handlers);
    },
    onerror(err) {
      handlers.onError?.(err?.message || '连接中断');
      throw err; // 抛出以停止 fetch-event-source 自动重试
    },
  });
  return controller;
}
