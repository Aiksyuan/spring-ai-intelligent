/**
 * 按 SSE 事件名分发到对应回调。done 事件 data 为 JSON，解析失败回退到 onError。
 * handlers: { onMessage(text), onDone(obj), onError(msg) }
 */
export function dispatchSseEvent({ event, data }, handlers) {
  switch (event) {
    case 'message':
      handlers.onMessage?.(data);
      break;
    case 'done':
      try {
        handlers.onDone?.(JSON.parse(data));
      } catch {
        handlers.onError?.('完成事件解析失败');
      }
      break;
    case 'error': {
      try {
        const parsed = JSON.parse(data);
        handlers.onError?.(parsed.error ?? data, parsed);
      } catch {
        handlers.onError?.(data, null);
      }
      break;
    }
    default:
      // tool 等未知事件本阶段忽略
      break;
  }
}
