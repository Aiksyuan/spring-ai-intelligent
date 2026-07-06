<template>
  <el-container class="chat-layout">
    <el-aside width="260px" class="aside">
      <ConversationList
        :conversations="store.conversations"
        :current-id="store.currentId"
        @new="onNew"
        @select="onSelect"
        @delete="onDelete"
        @rename="onRename"
      />
    </el-aside>
    <el-container>
      <el-header class="header">
        <ModelSelector :models="store.models" v-model="currentModel" />
        <div class="spacer" />
        <span>{{ auth.user?.nickname || auth.user?.username }}</span>
        <el-button link @click="logout">退出</el-button>
      </el-header>
      <el-main class="main">
        <MessageList :messages="store.messages" />
      </el-main>
      <MessageInput :disabled="store.streaming || !store.currentId" @send="onSend" />
    </el-container>
  </el-container>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import ConversationList from '../components/ConversationList.vue';
import ModelSelector from '../components/ModelSelector.vue';
import MessageList from '../components/MessageList.vue';
import MessageInput from '../components/MessageInput.vue';
import { useConversationStore } from '../stores/conversation.js';
import { useAuthStore } from '../stores/auth.js';
import { streamChat } from '../api/chat.js';

const router = useRouter();
const store = useConversationStore();
const auth = useAuthStore();
const currentModel = ref('');

// Tracks the in-flight SSE stream so we can abort it when starting a new one
// or switching conversations, preventing stale deltas from landing in the store.
let currentStream = null;

onMounted(async () => {
  await store.loadModels();
  if (store.models.length) {
    currentModel.value = `${store.models[0].provider}:${store.models[0].model}`;
  }
  await store.loadConversations();
});

// 仅按第一个冒号拆分，避免模型名本身含冒号时被截断（provider 不含冒号）
function splitModel(value) {
  const idx = value.indexOf(':');
  return [value.slice(0, idx), value.slice(idx + 1)];
}

function abortStream() {
  if (currentStream) {
    currentStream.abort();
    currentStream = null;
  }
}

async function onNew() {
  if (!currentModel.value) { ElMessage.warning('请先选择模型'); return; }
  const [provider, model] = splitModel(currentModel.value);
  await store.create(provider, model);
}

async function onRename({ id, title }) {
  try {
    await store.rename(id, title);
  } catch (e) {
    ElMessage.error(e.message);
  }
}

async function onDelete(id) {
  // 删除的若是正在流式输出的当前会话，先中止流，避免 SSE 连接悬挂、服务端继续生成
  if (id === store.currentId) {
    abortStream();
  }
  await store.remove(id);
}

// Abort any in-flight stream then switch conversation
function onSelect(id) {
  abortStream();
  store.select(id);
}

function onSend(content) {
  if (!currentModel.value) { ElMessage.warning('请先选择模型'); return; }
  const [provider, model] = splitModel(currentModel.value);

  // Abort previous in-flight stream before starting a new one
  abortStream();

  store.pushUser(content);
  store.startAssistant();
  currentStream = streamChat(
    {
      conversationId: store.currentId,
      content,
      provider,
      model,
      kbId: store.currentKbId ?? undefined,
    },
    {
      onMessage: (t) => store.appendDelta(t),
      onDone: (data) => {
        currentStream = null;
        if (data?.messageId) store.replaceLastAssistantId(data.messageId, data.sources ?? null);
        store.finishStreaming();
      },
      onError: (msg, data) => {
        currentStream = null;
        store.appendDelta(`\n\n[错误] ${msg}`);
        if (data?.messageId) store.replaceLastAssistantId(data.messageId);
        store.finishStreaming();
      },
    },
  );
}

function logout() {
  auth.logout();
  router.push('/login');
}
</script>

<style scoped>
.chat-layout { height: 100vh; }
.aside { border-right: 1px solid #eee; background: #fafafa; }
.header { display: flex; align-items: center; gap: 12px; border-bottom: 1px solid #eee; }
.spacer { flex: 1; }
.main { padding: 0; display: flex; flex-direction: column; }
</style>
