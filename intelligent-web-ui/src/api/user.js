import client from './client.js';

export const getSettings = () => client.get('/user/settings');
export const saveSettings = (systemPrompt) => client.put('/user/settings', { systemPrompt });
