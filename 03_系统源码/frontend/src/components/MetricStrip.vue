<template>
  <!--
    指标条：替代「一排 KPI 卡片」。
    一屏最多出现一条，数字用同一条基线对齐，可点击的格子才给 hover 反馈，
    避免 4~8 个同权重卡片把注意力切碎。
  -->
  <div class="metrics" :style="{ '--metric-cols': columns }">
    <component
      :is="item.to || item.clickable ? 'button' : 'div'"
      v-for="(item, i) in items"
      :key="item.key || item.label"
      class="metric"
      :class="[{ 'is-zero': isEmpty(item.value) }, `tone-${item.tone || 'neutral'}`]"
      :type="item.to || item.clickable ? 'button' : undefined"
      :aria-label="item.to || item.clickable ? `${item.label} ${item.value ?? ''}` : undefined"
      :style="{ '--i': i }"
      @click="onClick(item)"
    >
      <span class="metric__label">
        <i class="metric__dot" :class="`is-${item.tone || 'neutral'}`" aria-hidden="true" />
        {{ item.label }}
      </span>
      <span class="metric__value">
        {{ item.value ?? '—' }}<small v-if="item.unit">{{ item.unit }}</small>
      </span>
      <span v-if="item.hint" class="metric__hint">{{ item.hint }}</span>
    </component>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'

const props = defineProps({
  /** [{ key, label, value, unit, hint, tone, to, clickable }] */
  items: { type: Array, default: () => [] },
  /** 大屏列数；窄屏由 theme.css 断点接管 */
  columns: { type: [Number, String], default: 4 }
})
const emit = defineEmits(['select'])
const router = useRouter()

/** 0 也照常显示，只是弱化配色——避免「没有数据」和「数字为 0」看起来一样。 */
const isEmpty = (v) => v === 0 || v === '0'

function onClick(item) {
  if (item.to) router.push(item.to)
  if (item.clickable || item.to) emit('select', item)
}
</script>

<style scoped>
/* 语义色数值：在假用橙、待审批用红，让真正需要注意的数字先跳出来；中性保持墨黑 */
.metric.tone-warning .metric__value { color: var(--warning); }
.metric.tone-danger .metric__value { color: var(--danger); }
.metric.tone-success .metric__value { color: var(--success); }
.metric.tone-brand .metric__value { color: var(--brand-600); }
.metric.tone-violet .metric__value { color: var(--violet); }
.metric.is-zero .metric__value { color: var(--ink-300); }
.metric.is-zero .metric__hint { color: var(--ink-300); }
</style>
