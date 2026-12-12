<template>
  <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!rows.length" @item-click="onClick" />
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /** [{ name: 类别名, count: 数量 }] */
  rows: { type: Array, default: () => [] },
  /** 中心主标题下方的说明文案。 */
  centerLabel: { type: String, default: '总数' },
  height: { type: String, default: '260px' },
  /** 图表文本替代标签。 */
  ariaLabel: { type: String, default: '' }
})
const emit = defineEmits(['item-click'])

const total = computed(() => props.rows.reduce((s, r) => s + Number(r.count || 0), 0))

const option = computed(() => ({
  color: t.palette,
  tooltip: { trigger: 'item', formatter: '{b}：{c}（{d}%）' },
  legend: {
    bottom: 0,
    type: 'scroll',
    textStyle: { color: t.text, fontSize: 12 },
    itemWidth: 12,
    itemHeight: 8
  },
  title: {
    text: String(total.value),
    subtext: props.centerLabel,
    left: 'center',
    top: '38%',
    textAlign: 'center',
    textStyle: { color: t.title, fontSize: 22, fontWeight: 700 },
    subtextStyle: { color: t.text, fontSize: 12 }
  },
  series: [
    {
      type: 'pie',
      radius: ['48%', '70%'],
      center: ['50%', '46%'],
      avoidLabelOverlap: true,
      label: { show: false },
      labelLine: { show: false },
      itemStyle: { borderColor: t.surface, borderWidth: 2 },
      data: props.rows.map((r) => ({
        name: r.name,
        value: Number(r.count || 0),
        itemStyle: r.itemStyle
      }))
    }
  ]
}))

function onClick(params) {
  const row = props.rows.find((r) => r.name === params.name)
  if (row) emit('item-click', { row, name: params.name, status: row.status, count: params.value })
}
</script>
