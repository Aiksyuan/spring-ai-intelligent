import { defineStore } from 'pinia';
import * as authApi from '../api/auth.js';

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: null,
    systemPrompt: '',
  }),
  getters: {
    isAuthenticated: (state) => !!state.token,
  },
  actions: {
    async login(username, password) {
      const data = await authApi.login(username, password);
      this.token = data.token;
      this.user = data.user;
      localStorage.setItem('token', data.token);
    },
    async register(username, password, nickname) {
      await authApi.register(username, password, nickname);
    },
    logout() {
      this.token = '';
      this.user = null;
      localStorage.removeItem('token');
    },
    async loadSettings() {
      const { getSettings } = await import('../api/user.js');
      const resp = await getSettings();
      this.systemPrompt = resp?.systemPrompt ?? '';
    },
    async saveSettings(systemPrompt) {
      const { saveSettings } = await import('../api/user.js');
      await saveSettings(systemPrompt);
      this.systemPrompt = systemPrompt;
    },
  },
});
