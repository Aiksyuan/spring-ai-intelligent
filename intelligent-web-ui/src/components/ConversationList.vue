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
      <span class="actions">
        <el-icon class="edit" @click.stop="onRename(c)"><Edit /></el-icon>
        <el-icon class="del" @click.stop="$emit('delete', c.id)"><Delete /></el-icon>
      </span>
    </div>
    <div class="nav-footer">
      <router-link to="/kb" class="kb-nav-link">
        <el-icon><Collection /></el-icon>
        知识库
      </router-link>
      <router-link to="/settings" class="kb-nav-link">
        <el-icon><Setting /></el-icon>
        设置
      </router-link>
    </div>
  </div>
</template>

<script setup>
import { Delete, Edit, Collection, Setting } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
defineProps({ conversations: Array, currentId: String });
const emit = defineEmits(['new', 'select', 'delete', 'rename']);

async function onRename(c) {
  try {
    const { value } = await ElMessageBox.prompt('请输入新的会话名称', '重命名', {
      inputValue: c.title,
      inputValidator: (v) => (v && v.trim() ? true : '名称不能为空'),
      confirmButtonText: '确定',
      cancelButtonText: '取消',
    });
    const title = value.trim();
    if (title && title !== c.title) {
      emit('rename', { id: c.id, title });
    }
  } catch {
    // 用户取消，忽略
  }
}
</script>

<style scoped>
.conv-list { padding: 8px; display: flex; flex-direction: column; height: 100%; }
.conv-item { display: flex; justify-content: space-between; align-items: center; padding: 8px; border-radius: 6px; cursor: pointer; }
.conv-item:hover { background: #f0f2f5; }
.conv-item.active { background: #e6f0ff; }
.title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1; }
.actions { display: flex; gap: 6px; visibility: hidden; flex-shrink: 0; }
.conv-item:hover .actions { visibility: visible; }
.edit:hover, .del:hover { color: #409eff; }
.nav-footer { margin-top: auto; border-top: 1px solid #eee; padding-top: 8px; }
.kb-nav-link { display: flex; align-items: center; gap: 6px; padding: 8px; border-radius: 6px; color: #666; text-decoration: none; font-size: 13px; }
.kb-nav-link:hover { color: #409eff; background: #f0f2f5; }
.kb-nav-link.router-link-active { color: #409eff; }
</style>
