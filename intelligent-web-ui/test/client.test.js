import { describe, it, expect, beforeEach, vi } from 'vitest';
import { unwrapResult, buildAuthHeader, handleUnauthorized } from '../src/api/client.js';

describe('api client helpers', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('buildAuthHeader returns Bearer header when token present', () => {
    localStorage.setItem('token', 'abc123');
    expect(buildAuthHeader()).toEqual({ Authorization: 'Bearer abc123' });
  });

  it('buildAuthHeader returns empty object when no token', () => {
    expect(buildAuthHeader()).toEqual({});
  });

  it('unwrapResult returns data when code is 0', () => {
    expect(unwrapResult({ code: 0, message: '成功', data: { id: '1' } })).toEqual({ id: '1' });
  });

  it('unwrapResult throws with message when code is non-zero', () => {
    expect(() => unwrapResult({ code: 40001, message: '用户名已存在', data: null }))
      .toThrowError('用户名已存在');
  });

  it('handleUnauthorized clears token and invokes redirect callback', () => {
    localStorage.setItem('token', 'abc');
    const redirect = vi.fn();
    handleUnauthorized(redirect);
    expect(localStorage.getItem('token')).toBeNull();
    expect(redirect).toHaveBeenCalledOnce();
  });
});
