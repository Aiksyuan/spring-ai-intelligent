import client from './client.js';

export function listKbs() {
  return client.get('/kb');
}

export function createKb(name, description) {
  return client.post('/kb', { name, description });
}

export function deleteKb(kbId) {
  return client.delete(`/kb/${kbId}`);
}

export function listDocuments(kbId) {
  return client.get(`/kb/${kbId}/documents`);
}

export function uploadDocument(kbId, file) {
  const form = new FormData();
  form.append('file', file);
  return client.post(`/kb/${kbId}/documents`, form);
}

export function deleteDocument(kbId, docId) {
  return client.delete(`/kb/${kbId}/documents/${docId}`);
}
