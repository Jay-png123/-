<template>
  <el-tooltip :content="value" placement="top" :show-after="300">
    <button type="button" class="req-no" :class="{ 'is-plain': !copyable }" @click.stop="copy">
      <span class="ui-code">{{ display }}</span>
      <el-icon v-if="copyable" class="copy"><CopyDocument /></el-icon>
    </button>
  </el-tooltip>
</template>

<script setup>
import { computed } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  value: { type: String, default: '' },
  copyable: { type: Boolean, default: true },
  /** 是否完整展示单号（默认省略中间位，只在有专门一列时用全量） */
  full: { type: Boolean, default: false }
})

/** 单号前 6 位含 LV+年份，后 6 位是随机尾号，中间省略不丢辨识度。 */
const display = computed(() => {
  const v = String(props.value || '')
  if (props.full) return v || '—'
  return v.length > 16 ? `${v.slice(0, 6)}…${v.slice(-6)}` : (v || '—')
})

async function copy() {
  if (!props.copyable || !props.value) return
  try {
    await navigator.clipboard.writeText(props.value)
    ElMessage.success('单号已复制')
  } catch (e) {
    ElMessage.warning('复制失败，请手动选择单号')
  }
}
</script>

<style scoped>
.req-no {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  font-family: var(--font-num);
}
.req-no.is-plain { cursor: default; }
.req-no .ui-code { font-size: 13px; color: var(--ink-500); }
.req-no:hover .ui-code { color: var(--brand-600); }
.copy { font-size: 13px; color: var(--ink-300); }
.req-no:hover .copy { color: var(--brand-500); }
/* 完整单号在窄列里要能截断，不能把表格撑破 */
.req-no .ui-code { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
