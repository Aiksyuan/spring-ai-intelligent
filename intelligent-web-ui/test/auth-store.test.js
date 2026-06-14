import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/auth.js', () => ({
  login: vi.fn(),
  register: vi.fn(),
  me: vi.fn(),
}));

import * as authApi from '../src/api/auth.js';
import { useAuthStore } from '../src/stores/auth.js';

describe('auth store', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    localStorage.clear();
    vi.clearAllMocks();
  });

  it('login stores token and user', async () => {
    authApi.login.mockResolvedValue({ token: 'tok', user: { id: '1', username: 'alice', nickname: 'Alice' } });
    const store = useAuthStore();
    await store.login('alice', 'password123');
    expect(store.token).toBe('tok');
    expect(store.user.username).toBe('alice');
    expect(localStorage.getItem('token')).toBe('tok');
    expect(store.isAuthenticated).toBe(true);
  });

  it('logout clears token and user', async () => {
    const store = useAuthStore();
    store.token = 'tok';
    store.user = { id: '1', username: 'alice' };
    localStorage.setItem('token', 'tok');
    store.logout();
    expect(store.token).toBe('');
    expect(store.user).toBeNull();
    expect(localStorage.getItem('token')).toBeNull();
    expect(store.isAuthenticated).toBe(false);
  });

  it('initializes token from localStorage', () => {
    localStorage.setItem('token', 'persisted');
    const store = useAuthStore();
    expect(store.token).toBe('persisted');
    expect(store.isAuthenticated).toBe(true);
  });
});
