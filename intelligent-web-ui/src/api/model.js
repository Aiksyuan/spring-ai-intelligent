import client from './client.js';

export function listModels() {
  return client.get('/models');
}
