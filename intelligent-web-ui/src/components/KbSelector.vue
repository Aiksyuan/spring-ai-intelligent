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
const readyMap = ref({});
const loadingKbs = ref(false);
const localKbId = ref(store.currentKbId ? String(store.currentKbId) : null);

watch(() => store.currentKbId, (val) => {
  localKbId.value = val ? String(val) : null;
});

const selectedName = computed(() => {
  if (!store.currentKbId) return '';
  const kb = kbs.value.find((k) => String(k.id) === String(store.currentKbId));
  if (!kb) return '';
  return kb.name.length > 8 ? kb.name.slice(0, 8) + '…' : kb.name;
});

watch(visible, async (open) => {
  if (!open) return;
  loadingKbs.value = true;
  try {
    const list = await kbApi.listKbs();
    kbs.value = list;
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
