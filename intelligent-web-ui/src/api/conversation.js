import client from './client.js';

export function listConversations() {
  return client.get('/conversations');
}

export function createConversation(provider, model, title) {
  return client.post('/conversations', { provider, model, title });
}

export function renameConversation(id, title) {
  return client.put(`/conversations/${id}`, { title });
}

export function deleteConversation(id) {
  return client.delete(`/conversations/${id}`);
}

export function listMessages(id) {
  return client.get(`/conversations/${id}/messages`);
}
