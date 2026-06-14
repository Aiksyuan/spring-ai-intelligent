import { describe, it, expect, vi } from 'vitest';
import { dispatchSseEvent } from '../src/utils/sse.js';

describe('dispatchSseEvent', () => {
  it('routes message event to onMessage with raw text', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'message', data: '你好' }, h);
    expect(h.onMessage).toHaveBeenCalledWith('你好');
    expect(h.onDone).not.toHaveBeenCalled();
  });

  it('routes done event to onDone with parsed JSON', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'done', data: '{"messageId":"123","usage":{"prompt":5,"completion":7}}' }, h);
    expect(h.onDone).toHaveBeenCalledWith({ messageId: '123', usage: { prompt: 5, completion: 7 } });
  });

  it('routes error event to onError with message string', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'error', data: '对话生成失败：超时' }, h);
    expect(h.onError).toHaveBeenCalledWith('对话生成失败：超时');
  });

  it('ignores unknown event types without throwing', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    expect(() => dispatchSseEvent({ event: 'tool', data: 'x' }, h)).not.toThrow();
  });

  it('done with malformed JSON falls back to onError', () => {
    const h = { onMessage: vi.fn(), onDone: vi.fn(), onError: vi.fn() };
    dispatchSseEvent({ event: 'done', data: 'not-json' }, h);
    expect(h.onDone).not.toHaveBeenCalled();
    expect(h.onError).toHaveBeenCalled();
  });
});
