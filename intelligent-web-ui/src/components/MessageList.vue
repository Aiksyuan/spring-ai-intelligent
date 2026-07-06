<template>
  <div class="msg-list" ref="listEl">
    <div v-for="m in messages" :key="m.id" :class="['msg', m.role]">
      <div class="bubble" v-html="render(m.content)"></div>
      <span v-if="m.interrupted" class="interrupted">（已中断）</span>
      <el-collapse v-if="m.role === 'assistant' && m.sources && m.sources.length" class="sources-collapse">
        <el-collapse-item title="参考来源" name="sources">
          <div v-for="s in m.sources" :key="s.index" class="source-item">
            <span class="source-index">[{{ s.index }}]</span>
            <span class="source-filename">{{ s.filename }}</span>
            <span class="source-excerpt">{{ s.excerpt }}</span>
          </div>
        </el-collapse-item>
      </el-collapse>
      <div v-if="m.role === 'assistant'" class="feedback-bar">
        <span
          :class="['fb-btn', { active: m.feedback === 1 }]"
          :title="m.feedback === 1 ? '取消赞' : '赞'"
          @click="onFeedback(m, 1)"
        >
          <svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor">
            <path d="M1 21h4V9H1v12zm22-11c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.59 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2z"/>
          </svg>
        </span>
        <span
          :class="['fb-btn', { active: m.feedback === -1 }]"
          :title="m.feedback === -1 ? '取消踩' : '踩'"
          @click="onFeedback(m, -1)"
        >
          <svg viewBox="0 0 24 24" width="14" height="14" fill="currentColor">
            <path d="M15 3H6c-.83 0-1.54.5-1.84 1.22l-3.02 7.05c-.09.23-.14.47-.14.73v2c0 1.1.9 2 2 2h6.31l-.95 4.57-.03.32c0 .41.17.79.44 1.06L9.83 23l6.59-6.59c.36-.36.58-.86.58-1.41V5c0-1.1-.9-2-2-2zm4 0v12h4V3h-4z"/>
          </svg>
        </span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, nextTick } from 'vue';
import { ElMessage } from 'element-plus';
import MarkdownIt from 'markdown-it';
import hljs from 'highlight.js';
import 'highlight.js/styles/github.css';
import { useConversationStore } from '../stores/conversation.js';

const props = defineProps({ messages: Array });
const store = useConversationStore();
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

async function onFeedback(msg, value) {
  if (!msg.id || String(msg.id).startsWith('tmp-')) return;
  try {
    await store.submitFeedback(msg.id, value);
  } catch (e) {
    ElMessage.error(e.message || '操作失败');
  }
}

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
.sources-collapse { margin-top: 8px; font-size: 12px; }
.source-item { display: flex; gap: 6px; padding: 4px 0; border-bottom: 1px solid #f0f0f0; line-height: 1.4; }
.source-index { color: #409eff; flex-shrink: 0; font-weight: 600; }
.source-filename { color: #666; flex-shrink: 0; }
.source-excerpt { color: #999; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.feedback-bar { display: flex; gap: 8px; margin-top: 4px; padding-left: 2px; }
.fb-btn { display: inline-flex; align-items: center; color: #bbb; cursor: pointer; transition: color 0.15s; }
.fb-btn:hover { color: #409eff; }
.fb-btn.active { color: #409eff; }
</style>
