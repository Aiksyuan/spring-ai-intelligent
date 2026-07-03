<template>
  <div class="kb-detail-page">
    <div class="kb-detail-header">
      <div style="display:flex;align-items:center;gap:12px">
        <el-button link @click="router.push('/chat')">&larr; 返回会话</el-button>
        <el-breadcrumb separator="/">
          <el-breadcrumb-item :to="{ path: '/kb' }">知识库</el-breadcrumb-item>
          <el-breadcrumb-item>{{ kbName }}</el-breadcrumb-item>
        </el-breadcrumb>
      </div>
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
const MAX_POLLS = 100;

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
    pollCount = 0;
    await loadDocs();
  } catch (e) {
    ElMessage.error(e.message);
  } finally {
    uploading.value = false;
  }
  return false;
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
