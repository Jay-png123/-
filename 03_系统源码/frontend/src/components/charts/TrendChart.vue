<template>
  <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!rows.length" @item-click="onClick" />
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /** [{ day: 'YYYY-MM-DD', count: 人次, days: 天数 }] */
  rows: { type: Array, default: () => [] },
  height: { type: String, default: '280px' },
  /** 图表文本替代标签。 */
  ariaLabel: { type: String, default: '' }
})
const emit = defineEmits(['item-click'])

const option = computed(() => {
  const days = props.rows.map((r) => (r.day ? String(r.day).slice(5) : ''))
  const counts = props.rows.map((r) => Number(r.count || 0))
  const leaveDays = props.rows.map((r) => Number(r.days || 0))
  return {
    color: [t.brand, t.violet],
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (ps) => {
        const row = props.rows[ps?.[0]?.dataIndex]
        if (!row) return ''
        const day = row.day ? String(row.day).slice(5) : ''
        return `${day}　${Number(row.count || 0)} 人次 · ${Number(row.days || 0)} 天`
      }
    },
    legend: {
      top: 0,
      left: 0,
      textStyle: { color: t.text, fontSize: 12 },
      itemWidth: 14,
      itemHeight: 8
    },
    grid: { left: 8, right: 8, top: 36, bottom: 24, containLabel: true },
    xAxis: {
      type: 'category',
      data: days,
      axisLine: { lineStyle: { color: t.line } },
      axisTick: { show: false },
      axisLabel: { color: t.text, fontSize: 11, hideOverlap: true }
    },
    yAxis: [
      {
        type: 'value',
        axisLabel: { color: t.text, fontSize: 11 },
        splitLine: { lineStyle: { color: t.split } }
      },
      {
        type: 'value',
        axisLabel: { color: t.text, fontSize: 11 },
        splitLine: { show: false }
      }
    ],
    series: [
      {
        name: '人次（柱）',
        type: 'bar',
        data: counts,
        barMaxWidth: 20,
        itemStyle: { borderRadius: [4, 4, 0, 0], color: t.brand }
      },
      {
        name: '天数（线）',
        type: 'line',
        yAxisIndex: 1,
        data: leaveDays,
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { width: 2, color: t.violet },
        itemStyle: { color: t.violet }
      }
    ]
  }
})

function onClick(params) {
  if (!props.rows[params.dataIndex]) return
  emit('item-click', { row: props.rows[params.dataIndex], seriesType: params.seriesType })
}
</script>
