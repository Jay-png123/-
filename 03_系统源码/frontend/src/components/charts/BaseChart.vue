<template>
  <div class="base-chart" :style="{ height }">
    <el-empty v-if="empty" description="所选范围内暂无数据" :image-size="56" />
    <div v-else role="img" :aria-label="ariaLabel || undefined" class="chart-wrap">
      <v-chart
        :option="chartOption"
        :autoresize="true"
        @click="onClick"
      />
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { use } from 'echarts/core'
import { BarChart, LineChart, PieChart, HeatmapChart } from 'echarts/charts'
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  DataZoomComponent,
  VisualMapComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import VChart from 'vue-echarts'

// 按需注册：柱/线/饼/热力图与网格、提示框、图例、标题、缩放、视觉映射（热力图颜色条）组件。
use([
  BarChart,
  LineChart,
  PieChart,
  HeatmapChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  DataZoomComponent,
  VisualMapComponent,
  CanvasRenderer
])

const props = defineProps({
  /** ECharts option，由各业务图表组件计算后传入。 */
  option: { type: Object, required: true },
  /** 容器高度，支持 CSS 长度。 */
  height: { type: String, default: '280px' },
  /** 是否空数据：true 时渲染占位，避免 ECharts 挂空图。 */
  empty: { type: Boolean, default: false },
  /** 图表文本替代标签，供读屏朗读；为空则不启用 aria 描述。 */
  ariaLabel: { type: String, default: '' }
})

const emit = defineEmits(['item-click'])

/**
 * 关闭 ECharts 内部 aria：读屏描述统一由外层 `.chart-wrap` 的 role=img / aria-label 承担，
 * 避免 ECharts 6 内部模板拼出 “null…” 前缀，并消除 chart-wrap 与 echarts-host 双层 img 重复播报。
 */
const chartOption = computed(() => ({
  ...props.option,
  aria: { enabled: false }
}))

function onClick(params) {
  // 透传点击事件载荷，业务组件据此下钻；无下钻对象时不处理。
  emit('item-click', params)
}
</script>

<style scoped>
.base-chart { width: 100%; min-width: 0; }
.chart-wrap { width: 100%; height: 100%; }
.base-chart :deep(.v-chart) { width: 100%; height: 100%; }
</style>
