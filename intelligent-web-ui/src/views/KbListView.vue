<template>
  <div class="kb-list-page">
    <div class="kb-page-header">
      <div style="display:flex;align-items:center;gap:12px">
        <el-button link @click="router.push('/chat')">&larr; 返回会话</el-button>
        <h2>知识库</h2>
      </div>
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
