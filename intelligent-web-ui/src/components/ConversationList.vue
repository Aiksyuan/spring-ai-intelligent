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
  </div>
</template>

<script setup>
import { Delete } from '@element-plus/icons-vue';
defineProps({ conversations: Array, currentId: String });
defineEmits(['new', 'select', 'delete']);
</script>

<style scoped>
.conv-list { padding: 8px; }
.conv-item { display: flex; justify-content: space-between; align-items: center; padding: 8px; border-radius: 6px; cursor: pointer; }
.conv-item:hover { background: #f0f2f5; }
.conv-item.active { background: #e6f0ff; }
.title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.del { visibility: hidden; }
.conv-item:hover .del { visibility: visible; }
</style>
