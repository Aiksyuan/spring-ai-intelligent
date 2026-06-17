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
