import client from './client.js';

export function login(username, password) {
  return client.post('/auth/login', { username, password });
}

export function register(username, password, nickname) {
  return client.post('/auth/register', { username, password, nickname });
}

export function me() {
  return client.get('/auth/me');
}
