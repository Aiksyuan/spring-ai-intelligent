import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/conversation.js', () => ({
  listConversations: vi.fn(),
  createConversation: vi.fn(),
  renameConversation: vi.fn(),
  deleteConversation: vi.fn(),
  listMessages: vi.fn(),
}));
vi.mock('../src/api/model.js', () => ({ listModels: vi.fn() }));

import * as convApi from '../src/api/conversation.js';
import * as modelApi from '../src/api/model.js';
import { useConversationStore } from '../src/stores/conversation.js';

describe('conversation store', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.clearAllMocks();
  });

  it('loadModels populates models', async () => {
    modelApi.listModels.mockResolvedValue([{ provider: 'glm', model: 'glm-5.1', vision: true, tools: true }]);
    const store = useConversationStore();
    await store.loadModels();
    expect(store.models).toHaveLength(1);
    expect(store.models[0].model).toBe('glm-5.1');
  });

  it('select loads messages for a conversation', async () => {
    convApi.listMessages.mockResolvedValue([
      { id: '1', role: 'user', content: '你好' },
      { id: '2', role: 'assistant', content: '你好！' },
    ]);
    const store = useConversationStore();
    await store.select('500');
    expect(store.currentId).toBe('500');
    expect(store.messages).toHaveLength(2);
  });

  it('pushUser + startAssistant + appendDelta builds streaming assistant message', () => {
    const store = useConversationStore();
    store.pushUser('在吗');
    store.startAssistant();
    store.appendDelta('你好');
    store.appendDelta('，世界');
    expect(store.messages).toHaveLength(2);
    expect(store.messages[0]).toMatchObject({ role: 'user', content: '在吗' });
    expect(store.messages[1]).toMatchObject({ role: 'assistant', content: '你好，世界' });
  });

  it('appendDelta ignores deltas after switching to another conversation', async () => {
    convApi.listMessages.mockResolvedValue([]);
    const store = useConversationStore();
    await store.select('A');
    store.startAssistant();        // 流式归属会话 A
    store.appendDelta('属于A');
    await store.select('B');       // 用户切到会话 B（A 的流仍在跑）
    store.appendDelta('迟到的A增量');
    // B 的消息不应被 A 的迟到增量污染
    expect(store.messages.every((m) => !m.content?.includes('迟到的A增量'))).toBe(true);
  });

  it('streaming flag toggles', () => {
    const store = useConversationStore();
    expect(store.streaming).toBe(false);
    store.startAssistant();
    expect(store.streaming).toBe(true);
    store.finishStreaming();
    expect(store.streaming).toBe(false);
  });

  it('createConversation prepends new conversation and selects it', async () => {
    convApi.createConversation.mockResolvedValue({ id: '900', title: '新会话', modelProvider: 'glm', modelName: 'glm-5.1' });
    convApi.listMessages.mockResolvedValue([]);
    const store = useConversationStore();
    await store.create('glm', 'glm-5.1');
    expect(store.conversations[0].id).toBe('900');
    expect(store.currentId).toBe('900');
  });
});
