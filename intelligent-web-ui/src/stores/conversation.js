import { defineStore } from 'pinia';
import * as convApi from '../api/conversation.js';
import * as modelApi from '../api/model.js';

export const useConversationStore = defineStore('conversation', {
  state: () => ({
    conversations: [],
    models: [],
    currentId: null,
    messages: [],
    streaming: false,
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
    async select(id) {
      this.currentId = id;
      this.messages = await convApi.listMessages(id);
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
      this.messages.push({ id: `tmp-a-${Date.now()}`, role: 'assistant', content: '' });
      this.streaming = true;
    },
    appendDelta(text) {
      const last = this.messages[this.messages.length - 1];
      if (last && last.role === 'assistant') {
        last.content += text;
      }
    },
    finishStreaming() {
      this.streaming = false;
    },
  },
});
