import { defineStore } from 'pinia';
import * as convApi from '../api/conversation.js';
import * as modelApi from '../api/model.js';

export const useConversationStore = defineStore('conversation', {
  state: () => ({
    conversations: [],
    models: [],
    currentId: null,
    currentKbId: null,
    messages: [],
    streaming: false,
    // 记录当前流式输出归属哪个会话，防止切换会话后旧流的增量串到新会话
    streamingConversationId: null,
  }),
  actions: {
    async loadModels() {
      this.models = await modelApi.listModels();
    },
    async loadConversations() {
      this.conversations = await convApi.listConversations();
    },
    async create(provider, model, title) {
      const conv = await convApi.createConversation(provider, model, title);
      this.conversations.unshift(conv);
      await this.select(conv.id);
      return conv;
    },
    setKb(kbId) {
      this.currentKbId = kbId;
    },
    async select(id) {
      this.currentId = id;
      this.currentKbId = null;
      this.streaming = false; // 切换会话即不再处于（前一会话的）流式状态，避免 UI 永久锁定
      this.streamingConversationId = null; // 清掉旧流归属，保持不变量清晰
      this.messages = [];
      const msgs = await convApi.listMessages(id);
      // 快速连续切换时，只采用仍是当前会话的那次加载结果，避免旧请求后到覆盖
      if (this.currentId === id) {
        this.messages = msgs;
      }
    },
    async rename(id, title) {
      await convApi.renameConversation(id, title);
      const c = this.conversations.find((x) => x.id === id);
      if (c) c.title = title;
    },
    async remove(id) {
      await convApi.deleteConversation(id);
      this.conversations = this.conversations.filter((x) => x.id !== id);
      if (this.currentId === id) {
        this.currentId = null;
        this.messages = [];
      }
    },
    pushUser(content) {
      this.messages.push({ id: `tmp-u-${Date.now()}`, role: 'user', content });
    },
    startAssistant() {
      this.streamingConversationId = this.currentId;
      this.messages.push({ id: `tmp-a-${Date.now()}`, role: 'assistant', content: '' });
      this.streaming = true;
    },
    appendDelta(text) {
      // 增量只追加到发起流式的那个会话；若用户已切走则丢弃，防止串台污染
      if (this.currentId !== this.streamingConversationId) {
        return;
      }
      const last = this.messages[this.messages.length - 1];
      if (last && last.role === 'assistant') {
        last.content += text;
      }
    },
    replaceLastAssistantId(realId, sources) {
      const last = this.messages[this.messages.length - 1];
      if (last && last.role === 'assistant' && String(last.id).startsWith('tmp-')) {
        last.id = String(realId);
        if (sources) last.sources = sources;
      }
    },
    finishStreaming() {
      this.streaming = false;
      this.streamingConversationId = null;
    },
    async submitFeedback(messageId, value) {
      const { submitFeedback: apiFeedback } = await import('../api/chat.js');
      const msg = this.messages.find((m) => m.id === messageId || m.id === String(messageId));
      const prev = msg?.feedback ?? null;
      if (msg) {
        msg.feedback = msg.feedback === value ? null : value;
      }
      try {
        await apiFeedback(messageId, value);
      } catch (e) {
        if (msg) msg.feedback = prev;
        throw e;
      }
    },
  },
});
