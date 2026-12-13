<template>
  <span class="status-tag" :class="[`tone-${tone}`, { 'is-sm': size === 'small' }]">
    <i class="status-dot" aria-hidden="true" />
    <span>{{ text }}</span>
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { CHECK_IN_STATUS, REQUEST_STATUS, requestStatusTone } from '../utils/leaveStatus'

const props = defineProps({
  status: { type: String, default: '' },
  label: { type: String, default: '' },
  tone: { type: String, default: '' },
  kind: { type: String, default: 'request' }, // request | checkin
  size: { type: String, default: 'default' }
})

/** 销假记录状态的本地 tone；申请状态统一从 leaveStatus 元数据取，避免第二份映射漂移。 */
const CHECKIN_TONES = {
  WAITING_COUNSELOR: 'warning',
  FOLLOW_UP: 'brand',
  COMPLETED: 'success'
}

const text = computed(() => {
  if (props.label) return props.label
  const dict = props.kind === 'checkin' ? CHECK_IN_STATUS : REQUEST_STATUS
  return dict[props.status]?.label || props.status || '—'
})

const tone = computed(() => {
  if (props.tone) return props.tone
  if (props.kind === 'checkin') return CHECKIN_TONES[props.status] || 'neutral'
  return requestStatusTone(props.status)
})
</script>

<style scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
}

.status-tag.is-sm { height: 23px; padding: 0 8px; font-size: 12.5px; }

.status-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
  flex: none;
}

.tone-brand { background: var(--brand-50); color: var(--brand-600); }
.tone-success { background: var(--success-soft); color: var(--success); }
.tone-warning { background: var(--warning-soft); color: var(--warning); }
.tone-danger { background: var(--danger-soft); color: var(--danger); }
.tone-violet { background: var(--violet-soft); color: var(--violet); }
.tone-neutral { background: var(--info-soft); color: var(--info); }
</style>
