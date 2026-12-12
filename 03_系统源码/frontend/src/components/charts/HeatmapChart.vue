<template>
  <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!classes.length || !types.length" />
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /**
   * [{ classId, className, typeName, count }]，班级 × 假别交叉计数。
   * 行列由组件自行从数据里归纳，不依赖后端保证枚举完整。
   */
  rows: { type: Array, default: () => [] },
  /** 热力图最多展示的班级数（按请假总人次降序取前 N，避免班级过多时挤成马赛克）。 */
  maxClasses: { type: Number, default: 12 },
  height: { type: String, default: '300px' },
  ariaLabel: { type: String, default: '' }
})

/** 班级列（x 轴）：按总人次降序取前 maxClasses。 */
const classes = computed(() => {
  const totals = new Map()
  props.rows.forEach((r) => {
    const key = r.classId ?? r.className
    totals.set(key, (totals.get(key) || 0) + Number(r.count || 0))
  })
  const order = [...totals.entries()].sort((a, b) => b[1] - a[1]).slice(0, props.maxClasses).map((e) => e[0])
  return order.map((key) => {
    const hit = props.rows.find((r) => (r.classId ?? r.className) === key)
    return { key, name: hit?.className || String(key) }
  })
})

/** 假别行（y 轴）：按总人次降序。 */
const types = computed(() => {
  const totals = new Map()
  props.rows.forEach((r) => {
    totals.set(r.typeName, (totals.get(r.typeName) || 0) + Number(r.count || 0))
  })
  return [...totals.entries()].sort((a, b) => b[1] - a[1]).map((e) => e[0])
})

/** 值矩阵 [x=班级, y=假别]；缺失组合按 0 填充，热力图必须矩形完整。 */
const matrix = computed(() =>
  classes.value.map((c) =>
    types.value.map((ty) => {
      const hit = props.rows.find((r) => (r.classId ?? r.className) === c.key && r.typeName === ty)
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
      formatter: (p) => `${classes.value[p.value[0]].name} · ${types.value[p.value[1]]}：${p.value[2]} 人次`
    },
    // 图区上方留出一行给色带，避免色带压住横轴班级标签
    grid: { left: 8, right: 16, top: 30, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: classes.value.map((c) => c.name),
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
