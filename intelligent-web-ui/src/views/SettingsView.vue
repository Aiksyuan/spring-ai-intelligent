<template>
  <div class="settings-wrap">
    <div class="settings-card">
      <h2 class="title">设置</h2>
      <el-form label-position="top">
        <el-form-item label="全局 System Prompt">
          <el-input
            v-model="systemPrompt"
            type="textarea"
            :rows="8"
            :maxlength="2000"
            show-word-limit
            placeholder="设置模型的角色与行为，如：你是一名专业的法律顾问，回答需严谨、引用具体条款..."
          />
        </el-form-item>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { useAuthStore } from '../stores/auth.js';

const auth = useAuthStore();
const systemPrompt = ref('');
const saving = ref(false);

onMounted(async () => {
  await auth.loadSettings();
  systemPrompt.value = auth.systemPrompt;
});

async function onSave() {
  saving.value = true;
  try {
    await auth.saveSettings(systemPrompt.value);
    ElMessage.success('保存成功');
  } catch (e) {
    ElMessage.error('保存失败');
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.settings-wrap { display: flex; justify-content: center; padding: 40px 16px; min-height: 100vh; background: #f5f7fa; }
.settings-card { background: #fff; border-radius: 8px; padding: 32px; width: 100%; max-width: 640px; box-shadow: 0 2px 8px rgba(0,0,0,.06); }
.title { margin: 0 0 24px; font-size: 18px; font-weight: 600; }
</style>
