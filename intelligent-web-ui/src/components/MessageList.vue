<template>
  <div class="msg-list" ref="listEl">
    <div v-for="m in messages" :key="m.id" :class="['msg', m.role]">
      <div class="bubble" v-html="render(m.content)"></div>
      <span v-if="m.interrupted" class="interrupted">（已中断）</span>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, nextTick } from 'vue';
import MarkdownIt from 'markdown-it';
import hljs from 'highlight.js';
import 'highlight.js/styles/github.css';

const props = defineProps({ messages: Array });
const listEl = ref(null);
const md = new MarkdownIt({
  highlight(str, lang) {
    if (lang && hljs.getLanguage(lang)) {
      try { return hljs.highlight(str, { language: lang }).value; } catch {}
    }
    return '';
  },
});

function render(content) {
  return md.render(content || '');
}

// 流式追加时自动滚到底：只盯消息条数与最后一条内容长度，O(1) 信号，避免全量 join 的 GC 压力
watch(
  () => `${props.messages.length}|${props.messages[props.messages.length - 1]?.content?.length ?? 0}`,
  async () => {
    await nextTick();
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight;
  },
);
</script>

<style scoped>
.msg-list { flex: 1; overflow-y: auto; padding: 16px; }
.msg { margin-bottom: 16px; display: flex; flex-direction: column; }
.msg.user { align-items: flex-end; }
.msg.assistant { align-items: flex-start; }
.bubble { max-width: 70%; padding: 10px 14px; border-radius: 10px; background: #f0f2f5; }
.msg.user .bubble { background: #d4e7ff; }
.interrupted { font-size: 12px; color: #f56c6c; }
</style>
