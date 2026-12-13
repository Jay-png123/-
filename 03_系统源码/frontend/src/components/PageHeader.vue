<template>
  <header class="page-header">
    <div class="ph-left">
      <button v-if="back" class="ph-back" type="button" aria-label="返回上一页" @click="onBack">
        <el-icon><ArrowLeft /></el-icon>
      </button>
      <div class="ph-text">
        <div v-if="eyebrow" class="ph-eyebrow">{{ eyebrow }}</div>
        <h1 class="ph-title">{{ title }}</h1>
        <p v-if="desc" class="ph-desc">{{ desc }}</p>
      </div>
    </div>
    <div v-if="$slots.actions || $slots.meta" class="ph-right">
      <div v-if="$slots.meta" class="ph-meta"><slot name="meta" /></div>
      <div v-if="$slots.actions" class="ph-actions"><slot name="actions" /></div>
    </div>
  </header>
</template>

<script setup>
import { useRouter } from 'vue-router'

defineProps({
  title: { type: String, required: true },
  desc: { type: String, default: '' },
  eyebrow: { type: String, default: '' },
  back: { type: Boolean, default: false }
})

const router = useRouter()
function onBack() {
  if (window.history.length > 1) router.back()
  else router.push('/dashboard')
}
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}

.ph-left { display: flex; align-items: flex-start; gap: 10px; min-width: 0; }

.ph-back {
  width: 34px;
  height: 34px;
  margin-top: 3px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface);
  color: var(--ink-600);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 16px;
  transition: background var(--dur) var(--ease), border-color var(--dur) var(--ease), color var(--dur) var(--ease);
}
.ph-back:hover { background: var(--bg-hover); border-color: #cfc9bf; color: var(--ink-900); }

.ph-text { min-width: 0; }

.ph-eyebrow {
  font-size: 12.5px;
  color: var(--brand-600);
  font-weight: 600;
  letter-spacing: .05em;
  margin-bottom: 3px;
}

.ph-title {
  margin: 0;
  font-size: 23px;
  line-height: 1.35;
  font-weight: 700;
  letter-spacing: -.02em;
  color: var(--ink-900);
}

.ph-desc {
  margin: 4px 0 0;
  font-size: 14px;
  color: var(--ink-500);
  line-height: 1.6;
  max-width: 68ch;
}

.ph-right { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.ph-meta { display: flex; align-items: center; gap: 8px; }
.ph-actions { display: flex; align-items: center; gap: 8px; flex: none; }

@media (max-width: 640px) {
  .page-header { align-items: flex-start; gap: 12px; }
  .ph-title { font-size: 18px; }
  .ph-right { width: 100%; }
  .ph-actions { width: 100%; }
  .ph-actions :deep(.el-button) { flex: 1; }
}
</style>
