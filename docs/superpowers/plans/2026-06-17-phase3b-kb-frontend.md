# 阶段 3b：知识库管理前端 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在现有 Vue 3 + Element Plus 聊天前端上增加知识库管理页（`/kb`、`/kb/:id`）和聊天时 RAG 知识库挂载（📚 Popover）。

**Architecture:** 新增 `src/api/kb.js`（REST 调用）；在 `conversation` store 加 `currentKbId` 状态；新增两个视图组件（KbListView、KbDetailView）和一个嵌入 MessageInput 的 KbSelector 选择器；路由守卫复用现有逻辑。

**Tech Stack:** Vue 3 Composition API、Element Plus、Pinia、Axios（复用现有 `src/api/client.js`）、Vue Router、Vitest。

**前置条件：** 后端阶段 3a 已合入 main（`/api/kb` 系列接口可用）；`cd intelligent-web-ui` 后 `npm install` 已完成；`npm test` 全绿（现有 4 个测试套件）。

**测试命令：** 在 `intelligent-web-ui/` 目录下执行 `npm test`（等同 `npx vitest run`）。

---

## 文件一览

| 操作 | 文件 |
|------|------|
| 新建 | `src/api/kb.js` |
| 新建 | `src/views/KbListView.vue` |
| 新建 | `src/views/KbDetailView.vue` |
| 新建 | `src/components/KbSelector.vue` |
| 新建 | `test/kb-store.test.js` |
| 修改 | `src/stores/conversation.js`（加 `currentKbId`） |
| 修改 | `src/router/index.js`（加两条路由） |
| 修改 | `src/components/ConversationList.vue`（底部导航入口） |
| 修改 | `src/components/MessageInput.vue`（嵌入 KbSelector） |
| 修改 | `src/views/ChatView.vue`（发送时带 `kbId`） |

---

### Task 1: API 层（`src/api/kb.js`）

**Files:**
- Create: `intelligent-web-ui/src/api/kb.js`

- [ ] **Step 1: 创建 kb.js**

`intelligent-web-ui/src/api/kb.js`：

```js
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
```

说明：`client` 的响应拦截器已经调用 `unwrapResult`，所有函数直接返回 `data` 字段；上传走 `multipart/form-data`，axios 会自动设置 `Content-Type`。

- [ ] **Step 2: Commit**

```bash
git add intelligent-web-ui/src/api/kb.js
git commit -m "feat: 知识库 API 层"
```

---

### Task 2: conversation store 加 `currentKbId`（TDD）

**Files:**
- Test: `intelligent-web-ui/test/kb-store.test.js`
- Modify: `intelligent-web-ui/src/stores/conversation.js`

- [ ] **Step 1: 写失败测试**

`intelligent-web-ui/test/kb-store.test.js`：

```js
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { setActivePinia, createPinia } from 'pinia';

vi.mock('../src/api/conversation.js', () => ({
  listConversations: vi.fn(),
  createConversation: vi.fn(),
  renameConversation: vi.fn(),
  deleteConversation: vi.fn(),
  listMessages: vi.fn().mockResolvedValue([]),
}));
vi.mock('../src/api/model.js', () => ({ listModels: vi.fn() }));

import { useConversationStore } from '../src/stores/conversation.js';

describe('currentKbId', () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  it('初始值为 null', () => {
    const store = useConversationStore();
    expect(store.currentKbId).toBeNull();
  });

  it('setKb 更新 currentKbId', () => {
    const store = useConversationStore();
    store.setKb('123');
    expect(store.currentKbId).toBe('123');
  });

  it('setKb(null) 清除 currentKbId', () => {
    const store = useConversationStore();
    store.setKb('123');
    store.setKb(null);
    expect(store.currentKbId).toBeNull();
  });

  it('select() 切换会话后重置 currentKbId', async () => {
    const store = useConversationStore();
    store.setKb('456');
    await store.select('conv-1');
    expect(store.currentKbId).toBeNull();
  });
});
```

- [ ] **Step 2: 运行确认失败**

```bash
cd intelligent-web-ui && npm test -- kb-store
```

Expected: 失败（`store.currentKbId` 不存在、`setKb` 未定义）。

- [ ] **Step 3: 修改 `src/stores/conversation.js`**

在 `state` 里加 `currentKbId: null`，在 `actions` 里加 `setKb` 并在 `select` 里重置：

```js
// state 里加：
currentKbId: null,

// actions 里加 setKb：
setKb(kbId) {
  this.currentKbId = kbId;
},

// select(id) 里，在 this.currentId = id; 之后加：
this.currentKbId = null;
```

完整 `select` action（含修改）：

```js
async select(id) {
  this.currentId = id;
  this.currentKbId = null;          // ← 新增：切换会话清空 KB 选择
  this.streaming = false;
  this.streamingConversationId = null;
  this.messages = [];
  const msgs = await convApi.listMessages(id);
  if (this.currentId === id) {
    this.messages = msgs;
  }
},
```

- [ ] **Step 4: 运行测试通过**

```bash
cd intelligent-web-ui && npm test -- kb-store
```

Expected: 4 tests passed。

- [ ] **Step 5: 全量测试确认不回归**

```bash
cd intelligent-web-ui && npm test
```

Expected: 全绿（原有 + 新增共 5 个 suite）。

- [ ] **Step 6: Commit**

```bash
git add intelligent-web-ui/test/kb-store.test.js intelligent-web-ui/src/stores/conversation.js
git commit -m "feat: conversation store 加 currentKbId"
```

---

### Task 3: 路由 + 侧边栏导航入口

**Files:**
- Modify: `intelligent-web-ui/src/router/index.js`
- Modify: `intelligent-web-ui/src/components/ConversationList.vue`

- [ ] **Step 1: 修改 `src/router/index.js`**

在 `routes` 数组里（`/chat` 路由之后）追加两条路由：

```js
{ path: '/kb',     name: 'kb',        component: () => import('../views/KbListView.vue') },
{ path: '/kb/:id', name: 'kb-detail', component: () => import('../views/KbDetailView.vue') },
```

路由守卫里已有 `to.name !== 'login'` 判断，`kb` 和 `kb-detail` 都会被守卫保护，无需额外修改。

- [ ] **Step 2: 修改 `src/components/ConversationList.vue`**

将现有模板从：
```html
<div class="conv-list">
  <el-button ...>+ 新会话</el-button>
  <div v-for="c in conversations" ...>...</div>
</div>
```
改为（整个文件替换）：

```vue
<template>
  <div class="conv-list">
    <el-button type="primary" @click="$emit('new')" style="width: 100%; margin-bottom: 8px">+ 新会话</el-button>
    <div
      v-for="c in conversations"
      :key="c.id"
      :class="['conv-item', { active: c.id === currentId }]"
      @click="$emit('select', c.id)"
    >
      <span class="title">{{ c.title }}</span>
      <el-icon class="del" @click.stop="$emit('delete', c.id)"><Delete /></el-icon>
    </div>
    <div class="nav-footer">
      <router-link to="/kb" class="kb-nav-link">
        <el-icon><Collection /></el-icon>
        知识库
      </router-link>
    </div>
  </div>
</template>

<script setup>
import { Delete, Collection } from '@element-plus/icons-vue';
defineProps({ conversations: Array, currentId: String });
defineEmits(['new', 'select', 'delete']);
</script>

<style scoped>
.conv-list { padding: 8px; display: flex; flex-direction: column; height: 100%; }
.conv-item { display: flex; justify-content: space-between; align-items: center; padding: 8px; border-radius: 6px; cursor: pointer; }
.conv-item:hover { background: #f0f2f5; }
.conv-item.active { background: #e6f0ff; }
.title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.del { visibility: hidden; }
.conv-item:hover .del { visibility: visible; }
.nav-footer { margin-top: auto; border-top: 1px solid #eee; padding-top: 8px; }
.kb-nav-link { display: flex; align-items: center; gap: 6px; padding: 8px; border-radius: 6px; color: #666; text-decoration: none; font-size: 13px; }
.kb-nav-link:hover { color: #409eff; background: #f0f2f5; }
.kb-nav-link.router-link-active { color: #409eff; }
</style>
```

注：`Collection` 是 Element Plus Icons 中的书架图标，已随 `@element-plus/icons-vue` 安装。

- [ ] **Step 3: Commit**

```bash
git add intelligent-web-ui/src/router/index.js intelligent-web-ui/src/components/ConversationList.vue
git commit -m "feat: 路由与侧边栏知识库导航入口"
```

---

### Task 4: KbListView（`/kb`）

**Files:**
- Create: `intelligent-web-ui/src/views/KbListView.vue`

- [ ] **Step 1: 创建 `src/views/KbListView.vue`**

```vue
<template>
  <div class="kb-list-page">
    <div class="kb-page-header">
      <h2>知识库</h2>
      <el-button type="primary" @click="showCreate = true">新建</el-button>
    </div>

    <el-empty
      v-if="!loading && kbs.length === 0"
      description="还没有知识库，点击新建开始"
    />

    <div v-else class="kb-grid" v-loading="loading">
      <div v-for="kb in kbs" :key="kb.id" class="kb-card" @click="goDetail(kb.id)">
        <div class="kb-card-header">
          <span class="kb-name">{{ kb.name }}</span>
          <el-popconfirm
            title="确认删除该知识库及其所有文档？"
            @confirm="onDelete(kb.id)"
          >
            <template #reference>
              <el-button
                link
                type="danger"
                size="small"
                @click.stop
              >
                <el-icon><Delete /></el-icon>
              </el-button>
            </template>
          </el-popconfirm>
        </div>
        <p class="kb-desc">{{ kb.description || '暂无描述' }}</p>
        <span class="kb-time">{{ formatTime(kb.updatedTime) }}</span>
      </div>
    </div>

    <el-dialog v-model="showCreate" title="新建知识库" width="400px" @closed="resetForm">
      <el-form :model="form" ref="formRef" :rules="rules" label-width="60px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入知识库名称" maxlength="64" show-word-limit />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            placeholder="可选，最长 255 字"
            maxlength="255"
            show-word-limit
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreate = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="onCreate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Delete } from '@element-plus/icons-vue';
import * as kbApi from '../api/kb.js';

const router = useRouter();
const kbs = ref([]);
const loading = ref(false);
const showCreate = ref(false);
const creating = ref(false);
const formRef = ref(null);
const form = ref({ name: '', description: '' });
const rules = {
  name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
};

async function load() {
  loading.value = true;
  try {
    kbs.value = await kbApi.listKbs();
  } catch (e) {
    ElMessage.error(e.message);
  } finally {
    loading.value = false;
  }
}

async function onCreate() {
  await formRef.value.validate();
  creating.value = true;
  try {
    await kbApi.createKb(form.value.name, form.value.description);
    showCreate.value = false;
    await load();
  } catch (e) {
    ElMessage.error(e.message);
  } finally {
    creating.value = false;
  }
}

async function onDelete(id) {
  try {
    await kbApi.deleteKb(id);
    kbs.value = kbs.value.filter((k) => String(k.id) !== String(id));
  } catch (e) {
    ElMessage.error(e.message);
  }
}

function goDetail(id) {
  router.push(`/kb/${id}`);
}

function formatTime(t) {
  if (!t) return '';
  return t.slice(0, 16).replace('T', ' ');
}

function resetForm() {
  form.value = { name: '', description: '' };
  formRef.value?.resetFields();
}

onMounted(load);
</script>

<style scoped>
.kb-list-page { padding: 24px; max-width: 900px; margin: 0 auto; }
.kb-page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px; }
.kb-page-header h2 { margin: 0; font-size: 20px; }
.kb-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; }
.kb-card { border: 1px solid #e8e8e8; border-radius: 8px; padding: 16px; cursor: pointer; transition: box-shadow 0.2s; }
.kb-card:hover { box-shadow: 0 2px 12px rgba(0, 0, 0, 0.1); }
.kb-card-header { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 8px; }
.kb-name { font-weight: 600; font-size: 15px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1; margin-right: 4px; }
.kb-desc { color: #666; font-size: 13px; margin: 0 0 12px; height: 36px; overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; }
.kb-time { color: #999; font-size: 12px; }
</style>
```

- [ ] **Step 2: 手动验收（需要后端运行）**

```bash
# 确保后端运行（docker + spring-boot jar）
cd intelligent-web-ui && npm run dev
```

在浏览器访问 `http://localhost:5173/kb`：
- [ ] 空状态文案显示"还没有知识库，点击新建开始"
- [ ] 点"新建"弹 Dialog，填名称创建成功后列表出现卡片
- [ ] 点删除图标 → popconfirm → 确认 → 卡片消失

- [ ] **Step 3: Commit**

```bash
git add intelligent-web-ui/src/views/KbListView.vue
git commit -m "feat: 知识库列表页（KbListView）"
```

---

### Task 5: KbDetailView（`/kb/:id`）

**Files:**
- Create: `intelligent-web-ui/src/views/KbDetailView.vue`

- [ ] **Step 1: 创建 `src/views/KbDetailView.vue`**

```vue
<template>
  <div class="kb-detail-page">
    <div class="kb-detail-header">
      <el-breadcrumb separator="/">
        <el-breadcrumb-item :to="{ path: '/kb' }">知识库</el-breadcrumb-item>
        <el-breadcrumb-item>{{ kbName }}</el-breadcrumb-item>
      </el-breadcrumb>
      <el-upload
        :before-upload="onUpload"
        :show-file-list="false"
        accept=".pdf,.doc,.docx,.txt,.md"
      >
        <el-button type="primary" :loading="uploading">上传文档</el-button>
      </el-upload>
    </div>

    <el-empty
      v-if="!loading && docs.length === 0"
      description="还没有文档，点击上传开始"
      style="margin-top: 40px"
    />

    <el-table v-else :data="docs" v-loading="loading" style="margin-top: 16px">
      <el-table-column label="文件名" prop="filename" min-width="200" show-overflow-tooltip />
      <el-table-column label="状态" width="130">
        <template #default="{ row }">
          <span v-if="row.status === 'READY'" class="status-ready">● READY</span>
          <span v-else-if="row.status === 'PARSING'" class="status-parsing">
            <el-icon class="is-loading"><Loading /></el-icon> PARSING
          </span>
          <span v-else-if="row.status === 'timeout'" class="status-timeout">
            超时，请刷新页面
          </span>
          <el-tooltip v-else :content="row.failReason || '未知错误'" placement="top">
            <span class="status-failed">● FAILED</span>
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="Chunk 数" width="90" align="center">
        <template #default="{ row }">
          {{ row.chunkCount ?? '-' }}
        </template>
      </el-table-column>
      <el-table-column label="上传时间" width="150">
        <template #default="{ row }">
          {{ row.createdTime?.slice(0, 16).replace('T', ' ') }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="80" align="center">
        <template #default="{ row }">
          <el-popconfirm title="确认删除该文档？" @confirm="onDeleteDoc(row.id)">
            <template #reference>
              <el-button link type="danger" size="small">删除</el-button>
            </template>
          </el-popconfirm>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Loading } from '@element-plus/icons-vue';
import * as kbApi from '../api/kb.js';

const route = useRoute();
const kbId = route.params.id;

const kbName = ref('');
const docs = ref([]);
const loading = ref(false);
const uploading = ref(false);

let pollTimer = null;
let pollCount = 0;
const MAX_POLLS = 100; // 约 5 分钟

async function loadDocs() {
  try {
    docs.value = await kbApi.listDocuments(kbId);
    schedulePoll();
  } catch (e) {
    ElMessage.error(e.message);
  }
}

function schedulePoll() {
  clearTimeout(pollTimer);
  const hasParsing = docs.value.some((d) => d.status === 'PARSING');
  if (!hasParsing) return;

  if (pollCount >= MAX_POLLS) {
    docs.value = docs.value.map((d) =>
      d.status === 'PARSING' ? { ...d, status: 'timeout' } : d,
    );
    return;
  }
  pollCount++;
  pollTimer = setTimeout(loadDocs, 3000);
}

async function onUpload(file) {
  if (file.size > 20 * 1024 * 1024) {
    ElMessage.error('文件不能超过 20MB');
    return false;
  }
  uploading.value = true;
  try {
    await kbApi.uploadDocument(kbId, file);
    pollCount = 0; // 新文件上传后重置轮询计数
    await loadDocs();
  } catch (e) {
    ElMessage.error(e.message);
  } finally {
    uploading.value = false;
  }
  return false; // 阻止 el-upload 默认上传行为（我们手动上传）
}

async function onDeleteDoc(docId) {
  try {
    await kbApi.deleteDocument(kbId, docId);
    docs.value = docs.value.filter((d) => String(d.id) !== String(docId));
    schedulePoll();
  } catch (e) {
    ElMessage.error(e.message);
  }
}

onMounted(async () => {
  loading.value = true;
  try {
    // 后端无单条 KB 查询，用列表接口取名称
    const all = await kbApi.listKbs();
    const kb = all.find((k) => String(k.id) === String(kbId));
    kbName.value = kb?.name ?? kbId;
    await loadDocs();
  } finally {
    loading.value = false;
  }
});

onUnmounted(() => clearTimeout(pollTimer));
</script>

<style scoped>
.kb-detail-page { padding: 24px; max-width: 900px; margin: 0 auto; }
.kb-detail-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.status-ready  { color: #52c41a; }
.status-parsing { color: #1677ff; display: inline-flex; align-items: center; gap: 4px; }
.status-failed { color: #ff4d4f; cursor: help; }
.status-timeout { color: #faad14; font-size: 12px; }
</style>
```

- [ ] **Step 2: 手动验收**

访问 `http://localhost:5173/kb`，点进一个知识库：
- [ ] 面包屑显示"知识库 / {KB名称}"，点"知识库"能返回列表
- [ ] 上传一个 `.txt` 文件，状态先为 PARSING，~3 秒后刷新变 READY（需真实 DASHSCOPE_API_KEY）或 FAILED（无 key 时预期）
- [ ] FAILED 状态 hover 显示 failReason tooltip
- [ ] 删除文档后列表更新

- [ ] **Step 3: Commit**

```bash
git add intelligent-web-ui/src/views/KbDetailView.vue
git commit -m "feat: 知识库文档管理页（KbDetailView）"
```

---

### Task 6: KbSelector 组件

**Files:**
- Create: `intelligent-web-ui/src/components/KbSelector.vue`

- [ ] **Step 1: 创建 `src/components/KbSelector.vue`**

```vue
<template>
  <el-popover
    v-model:visible="visible"
    placement="top"
    :width="260"
    trigger="click"
    popper-style="padding: 12px 0;"
  >
    <template #reference>
      <div class="kb-trigger" :class="{ active: store.currentKbId }">
        <el-icon><Collection /></el-icon>
        <span v-if="selectedName" class="kb-trigger-name">{{ selectedName }}</span>
      </div>
    </template>

    <div class="kb-pop-inner" v-loading="loadingKbs">
      <div class="kb-pop-title">选择知识库</div>

      <el-empty
        v-if="!loadingKbs && kbs.length === 0"
        description="暂无知识库"
        :image-size="40"
      />

      <el-scrollbar v-else max-height="180px">
        <el-radio-group v-model="localKbId" class="kb-radio-group">
          <div v-for="kb in kbs" :key="kb.id" class="kb-radio-item">
            <el-radio
              :value="String(kb.id)"
              :disabled="!readyMap[kb.id]"
              @change="onSelect(String(kb.id))"
            >
              <span>{{ kb.name }}</span>
              <span v-if="!readyMap[kb.id]" class="kb-no-doc">暂无可用文档</span>
            </el-radio>
          </div>
        </el-radio-group>
      </el-scrollbar>

      <div v-if="localKbId" class="kb-pop-clear">
        <el-button link size="small" @click="onClear">清除选择</el-button>
      </div>

      <div class="kb-pop-footer">
        <router-link to="/kb" @click="visible = false">前往管理 →</router-link>
      </div>
    </div>
  </el-popover>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import { Collection } from '@element-plus/icons-vue';
import { useConversationStore } from '../stores/conversation.js';
import * as kbApi from '../api/kb.js';

const store = useConversationStore();
const visible = ref(false);
const kbs = ref([]);
const readyMap = ref({}); // { [kbId]: boolean }
const loadingKbs = ref(false);
const localKbId = ref(store.currentKbId ? String(store.currentKbId) : null);

// 同步 store → 本地（会话切换后 store.currentKbId 变 null）
watch(() => store.currentKbId, (val) => {
  localKbId.value = val ? String(val) : null;
});

const selectedName = computed(() => {
  if (!store.currentKbId) return '';
  const kb = kbs.value.find((k) => String(k.id) === String(store.currentKbId));
  if (!kb) return '';
  return kb.name.length > 8 ? kb.name.slice(0, 8) + '…' : kb.name;
});

// 每次打开 popover 时重新加载（确保数据最新）
watch(visible, async (open) => {
  if (!open) return;
  loadingKbs.value = true;
  try {
    const list = await kbApi.listKbs();
    kbs.value = list;
    // 并发检查每个 KB 是否有 READY 文档
    await Promise.all(
      list.map(async (kb) => {
        try {
          const docs = await kbApi.listDocuments(kb.id);
          readyMap.value[kb.id] = docs.some((d) => d.status === 'READY');
        } catch {
          readyMap.value[kb.id] = false;
        }
      }),
    );
  } finally {
    loadingKbs.value = false;
  }
});

function onSelect(id) {
  store.setKb(id);
  visible.value = false;
}

function onClear() {
  localKbId.value = null;
  store.setKb(null);
  visible.value = false;
}
</script>

<style scoped>
.kb-trigger {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 6px;
  border-radius: 4px;
  cursor: pointer;
  color: #909399;
  font-size: 14px;
  transition: color 0.2s;
}
.kb-trigger:hover { color: #409eff; }
.kb-trigger.active { color: #409eff; }
.kb-trigger-name { font-size: 12px; max-width: 72px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.kb-pop-inner { padding: 0 12px; }
.kb-pop-title { font-weight: 600; font-size: 13px; margin-bottom: 8px; color: #333; }
.kb-radio-group { display: flex; flex-direction: column; width: 100%; }
.kb-radio-item { padding: 4px 0; }
.kb-no-doc { color: #bbb; font-size: 11px; margin-left: 4px; }
.kb-pop-clear { margin-top: 8px; border-top: 1px solid #f0f0f0; padding-top: 6px; }
.kb-pop-footer { margin-top: 6px; font-size: 12px; }
.kb-pop-footer a { color: #409eff; text-decoration: none; }
.kb-pop-footer a:hover { text-decoration: underline; }
</style>
```

- [ ] **Step 2: Commit**

```bash
git add intelligent-web-ui/src/components/KbSelector.vue
git commit -m "feat: KbSelector 知识库选择器组件"
```

---

### Task 7: MessageInput 嵌入 KbSelector + ChatView 传 kbId

**Files:**
- Modify: `intelligent-web-ui/src/components/MessageInput.vue`
- Modify: `intelligent-web-ui/src/views/ChatView.vue`

- [ ] **Step 1: 修改 `src/components/MessageInput.vue`**

将整个文件替换为：

```vue
<template>
  <div class="input-area">
    <el-input
      v-model="text"
      type="textarea"
      :rows="2"
      placeholder="输入消息，Enter 发送，Shift+Enter 换行"
      :disabled="disabled"
      @keydown.enter.exact.prevent="send"
    />
    <KbSelector />
    <el-button type="primary" :disabled="disabled || !text.trim()" @click="send">发送</el-button>
  </div>
</template>

<script setup>
import { ref } from 'vue';
import KbSelector from './KbSelector.vue';

defineProps({ disabled: Boolean });
const emit = defineEmits(['send']);
const text = ref('');

function send() {
  if (!text.value.trim()) return;
  emit('send', text.value.trim());
  text.value = '';
}
</script>

<style scoped>
.input-area { display: flex; gap: 8px; padding: 12px; border-top: 1px solid #eee; align-items: flex-end; }
</style>
```

- [ ] **Step 2: 修改 `src/views/ChatView.vue`**

在 `onSend` 函数里，将 `streamChat` 调用从：

```js
currentStream = streamChat(
  { conversationId: store.currentId, content, provider, model },
  { ... }
);
```

改为（加 `kbId`）：

```js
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
    onDone: () => {
      currentStream = null;
      store.finishStreaming();
    },
    onError: (msg) => {
      currentStream = null;
      store.appendDelta(`\n\n[错误] ${msg}`);
      store.finishStreaming();
    },
  },
);
```

`kbId` 为 `undefined` 时 JSON 序列化后该字段不出现，后端走纯对话，无需额外判断。

- [ ] **Step 3: 全量测试**

```bash
cd intelligent-web-ui && npm test
```

Expected: 全绿（所有测试套件）。

- [ ] **Step 4: Commit**

```bash
git add intelligent-web-ui/src/components/MessageInput.vue intelligent-web-ui/src/views/ChatView.vue
git commit -m "feat: 聊天输入框集成 KbSelector，发送时带 kbId"
```

---

### Task 8: 构建验证 + 浏览器全流程验收

**Files:** 无新文件，验证现有实现。

- [ ] **Step 1: 构建验证**

```bash
cd intelligent-web-ui && npm run build
```

Expected: `dist/` 生成，无 TypeScript/lint 错误。若有警告但构建成功也可接受。

- [ ] **Step 2: 启动前端开发服务器**

```bash
cd intelligent-web-ui && npm run dev
```

确保后端也已启动（`docker compose up -d mysql redis-stack`，再启动 Spring Boot）。

- [ ] **Step 3: 全流程验收**

按以下步骤在浏览器（`http://localhost:5173`）验收：

**知识库管理：**
- [ ] 登录后，左侧边栏底部出现"知识库"入口（有书架图标）
- [ ] 点击跳转到 `/kb`，空状态文案正确
- [ ] 新建一个知识库，卡片出现
- [ ] 点卡片进入 `/kb/:id`，面包屑显示正确，可返回
- [ ] 上传一个 `.txt` 文件，状态徽章从 PARSING 变化（READY 或 FAILED 均属正常流转）
- [ ] 删除文档后消失

**RAG 聊天集成：**
- [ ] 聊天页输入框右侧出现 📚 图标（灰色）
- [ ] 点击弹出 Popover，列出知识库（有 READY 文档的可选，无的置灰）
- [ ] 选择一个 KB 后，图标变蓝，旁边显示 KB 名称缩略
- [ ] 发送消息（Network Tab 验证请求体含 `kbId` 字段）
- [ ] 切换会话后 KB 图标恢复灰色（currentKbId 清空）
- [ ] 点"清除选择"后图标恢复灰色

- [ ] **Step 4: Commit**

```bash
git add intelligent-web-ui/dist
git commit -m "feat: 阶段 3b 知识库前端完整实现"
```

注：若 `dist/` 在 `.gitignore` 里则不提交构建产物，只提交源码即可。

---

## 自检记录

**Spec 覆盖：**
- ✅ 独立 `/kb` + `/kb/:id` 两级路由
- ✅ ConversationList 底部导航入口
- ✅ KbListView：卡片列表、新建、删除、空状态
- ✅ KbDetailView：文档表格、状态徽章、轮询（3s/100次上限）、上传、删除
- ✅ KbSelector：📚 图标、Popover、只展示 READY 文档的 KB 可选、清除
- ✅ `currentKbId` 在 conversation store、会话切换清空
- ✅ streamChat 传 `kbId`
- ✅ `kb-store.test.js` 覆盖 `setKb`、`select` 清空

**类型一致性：**
- `store.setKb(id)` 在 Task 2 定义，Task 6/7 调用 ✅
- `kbApi.listKbs()`、`listDocuments(kbId)` 在 Task 1 定义，Task 4/5/6 调用 ✅
- `store.currentKbId` 在 Task 2 定义，Task 6/7 读取 ✅
- `String(kb.id)` vs `String(kbId)` 统一字符串比较（后端返回 Long 序列化为数字，前端统一转字符串）✅
