<template>
  <el-select v-model="selected" placeholder="选择模型" @change="onChange" style="width: 200px">
    <el-option
      v-for="m in models"
      :key="`${m.provider}:${m.model}`"
      :label="`${m.provider} / ${m.model}`"
      :value="`${m.provider}:${m.model}`"
    />
  </el-select>
</template>

<script setup>
import { ref, watch } from 'vue';
const props = defineProps({ models: Array, modelValue: String });
const emit = defineEmits(['update:modelValue']);
const selected = ref(props.modelValue);
watch(() => props.modelValue, (v) => { selected.value = v; });
function onChange(v) { emit('update:modelValue', v); }
</script>
