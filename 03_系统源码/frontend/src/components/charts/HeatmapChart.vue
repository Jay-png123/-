<template>
  <div class="heatmap">
    <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!rowsDim.length || !types.length" />
    <p v-if="rowsDim.length && (truncated || mergedRows > 0)" class="heatmap__note">
      <span v-if="truncated">按请假人次取前 {{ maxRows }} 个{{ rowLabel }}，</span>
      <span v-if="mergedRows > 0">其余 {{ mergedRows }} 个{{ rowLabel }}（合计 {{ mergedCount }} 人次）并入“其他”；</span>
      完整数据可看上方排名或导出明细。
    </p>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /**
   * 交叉计数行：[{ <rowIdField>, <rowNameField>, typeName, count }]。
   * 行维度由父级决定：全校看"专业 × 假别"，选中专业后看"班级 × 假别"。
   */
  rows: { type: Array, default: () => [] },
  /** 行对象的主键字段名，用于区分重名（专业/班级都可能有同名）。 */
  rowIdField: { type: String, default: 'classId' },
  /** 行对象的名称字段名。 */
  rowNameField: { type: String, default: 'className' },
  /** 行维度的中文名，用于提示文案。 */
  rowLabel: { type: String, default: '班级' },
  /** 最多展示的行数，超出部分合并为“其他”。 */
  maxRows: { type: Number, default: 12 },
  height: { type: String, default: '300px' },
  ariaLabel: { type: String, default: '' }
})

/** 行对象全集：按总人次降序。 */
const rowsDim = computed(() => {
  const totals = new Map()
  const names = new Map()
  props.rows.forEach((r) => {
    const key = r[props.rowIdField] ?? r[props.rowNameField]
    totals.set(key, (totals.get(key) || 0) + Number(r.count || 0))
    names.set(key, r[props.rowNameField] || String(key))
  })
  return [...totals.entries()].sort((a, b) => b[1] - a[1]).map(([key]) => ({ key, name: names.get(key) }))
})

const truncated = computed(() => rowsDim.value.length > props.maxRows)
const mergedRows = computed(() => Math.max(0, rowsDim.value.length - props.maxRows))

const keptKeys = computed(() => new Set(rowsDim.value.slice(0, props.maxRows).map((r) => r.key)))

const mergedCount = computed(() =>
  props.rows
    .filter((r) => !keptKeys.value.has(r[props.rowIdField] ?? r[props.rowNameField]))
    .reduce((s, r) => s + Number(r.count || 0), 0))

/** 展示用的行（前 N + 可选的"其他"合并行）。 */
const shownRows = computed(() => {
  const head = rowsDim.value.slice(0, props.maxRows)
  if (mergedRows.value === 0) return head
  return [...head, { key: '__other__', name: `其他 ${mergedRows.value} 个`, other: true }]
})

/** 假别列（y 轴）：按总人次降序。 */
const types = computed(() => {
  const totals = new Map()
  props.rows.forEach((r) => {
    totals.set(r.typeName, (totals.get(r.typeName) || 0) + Number(r.count || 0))
  })
  return [...totals.entries()].sort((a, b) => b[1] - a[1]).map((e) => e[0])
})

/** 值矩阵 [x=行对象, y=假别]；缺失组合按 0 填充，热力图必须矩形完整。 */
const matrix = computed(() =>
  shownRows.value.map((row) =>
    types.value.map((ty) => {
      if (row.other) {
        return props.rows
          .filter((r) => r.typeName === ty && !keptKeys.value.has(r[props.rowIdField] ?? r[props.rowNameField]))
          .reduce((s, r) => s + Number(r.count || 0), 0)
      }
      const hit = props.rows.find(
        (r) => (r[props.rowIdField] ?? r[props.rowNameField]) === row.key && r.typeName === ty
      )
      return Number(hit?.count || 0)
    })
  )
)

const option = computed(() => {
  const data = []
  matrix.value.forEach((row, x) => {
    row.forEach((v, y) => data.push([x, y, v]))
  })
  const maxVal = Math.max(1, ...data.map((d) => d[2]))
  // 数值标签颜色逐格自适应：色块接近最深时用白字，浅色块用深色文字
  const seriesData = data.map(([x, y, v]) => ({
    value: [x, y, v],
    label: { color: v / maxVal > 0.55 ? '#ffffff' : t.textStrong }
  }))
  return {
    tooltip: {
      formatter: (p) => `${shownRows.value[p.value[0]].name} · ${types.value[p.value[1]]}：${p.value[2]} 人次`
    },
    // 图区上方留出一行给色带，避免色带压住横轴标签
    grid: { left: 8, right: 16, top: 30, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: shownRows.value.map((c) => c.name),
      axisLine: { lineStyle: { color: t.line } },
      axisTick: { show: false },
      axisLabel: { color: t.textStrong, fontSize: 11, interval: 0, width: 90, overflow: 'truncate' },
      splitArea: { show: true, areaStyle: { color: [t.surface, t.surfaceAlt] } }
    },
    yAxis: {
      type: 'category',
      data: types.value,
      axisLine: { lineStyle: { color: t.line } },
      axisTick: { show: false },
      axisLabel: { color: t.textStrong, fontSize: 11 }
    },
    visualMap: {
      min: 0,
      max: maxVal,
      calculable: false,
      orient: 'horizontal',
      right: 0,
      top: 0,
      itemWidth: 12,
      itemHeight: 100,
      textStyle: { color: t.text, fontSize: 10 },
      inRange: { color: [t.brandLight, t.brandDeep] }
    },
    series: [
      {
        type: 'heatmap',
        data: seriesData,
        label: { show: true, fontSize: 10, formatter: (p) => String(p.value[2] || '') },
        emphasis: { itemStyle: { shadowBlur: 6, shadowColor: 'rgba(0,0,0,0.3)' } }
      }
    ]
  }
})
</script>

<style scoped>
.heatmap__note {
  margin: 8px 0 0;
  font-size: 11.5px;
  color: var(--ink-400);
  line-height: 1.6;
}
</style>
