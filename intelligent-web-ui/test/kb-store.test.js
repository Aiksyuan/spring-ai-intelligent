import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/conversation.js', () => ({
  listConversations: vi.fn(),
  createConversation: vi.fn(),
  renameConversation: vi.fn(),
  deleteConversation: vi.fn(),
  listMessages: vi.fn().mockResolvedValue([]),
}));
vi.mock('../src/api/model.js', () => ({ listModels: vi.fn() }));

import { useConversationStore } from '../src/stores/conversation.js';

describe('currentKbId', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  it('初始值为 null', () => {
    const store = useConversationStore();
    expect(store.currentKbId).toBeNull();
  });

  it('setKb 更新 currentKbId', () => {
    const store = useConversationStore();
    store.setKb('123');
    expect(store.currentKbId).toBe('123');
  });

  it('setKb(null) 清除 currentKbId', () => {
    const store = useConversationStore();
    store.setKb('123');
    store.setKb(null);
    expect(store.currentKbId).toBeNull();
  });

  it('select() 切换会话后重置 currentKbId', async () => {
    const store = useConversationStore();
    store.setKb('456');
    await store.select('conv-1');
    expect(store.currentKbId).toBeNull();
  });
});
