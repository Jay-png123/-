<template>
  <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!displayRows.length" @item-click="onClick" />
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /** [{ name: 类别名, count: 数量, itemStyle? }] */
  rows: { type: Array, default: () => [] },
  /** 中心主标题下方的说明文案。 */
  centerLabel: { type: String, default: '总数' },
  height: { type: String, default: '260px' },
  /**
   * 最多保留的扇区数，其余合并为“其他”。
   * 12 个专业时环图会变成一圈看不出差别的色块、图例也要滚半天；
   * 合并尾部后，头部类别仍可点击筛选，尾部只作为总量提示。
   */
  maxSlices: { type: Number, default: 6 },
  /** 图表文本替代标签。 */
  ariaLabel: { type: String, default: '' }
})
const emit = defineEmits(['item-click'])

/** 头部保留身份（可点击筛选），尾部合并为一条灰色“其他 N 项”。 */
const displayRows = computed(() => {
  const sorted = props.rows.slice().sort((a, b) => Number(b.count || 0) - Number(a.count || 0))
  if (sorted.length <= props.maxSlices) return sorted.map((r) => ({ ...r, merged: false }))
  const head = sorted.slice(0, props.maxSlices).map((r) => ({ ...r, merged: false }))
  const tail = sorted.slice(props.maxSlices)
  head.push({
    name: `其他 ${tail.length} 项`,
    count: tail.reduce((s, r) => s + Number(r.count || 0), 0),
    merged: true
  })
  return head
})

const total = computed(() => displayRows.value.reduce((s, r) => s + Number(r.count || 0), 0))

const option = computed(() => {
  const rows = displayRows.value
  const byName = new Map(rows.map((r) => [r.name, r]))
  return {
    color: t.palette,
    tooltip: {
      trigger: 'item',
      formatter: (p) => {
        const row = byName.get(p.name)
        const suffix = row?.merged ? '（已合并尾部类别）' : ''
        return `${p.name}${suffix}：${p.value}（${p.percent}%）`
      }
    },
    legend: {
      bottom: 0,
      type: 'scroll',
      textStyle: { color: t.text, fontSize: 12 },
      itemWidth: 12,
      itemHeight: 8,
      // 图例带数值：环图没有坐标轴，只写类别名就只剩"形状"，无法比较大小
      formatter: (name) => {
        const row = byName.get(name)
        return row ? `${name} ${row.count}` : name
      }
    },
    title: {
      text: String(total.value),
      subtext: props.centerLabel,
      left: 'center',
      top: '36%',
      textAlign: 'center',
      textStyle: { color: t.title, fontSize: 22, fontWeight: 700 },
      subtextStyle: { color: t.text, fontSize: 12 }
    },
    series: [
      {
        type: 'pie',
        radius: ['48%', '70%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        label: { show: false },
        labelLine: { show: false },
        itemStyle: { borderColor: t.surface, borderWidth: 2 },
        data: rows.map((r) => ({
          name: r.name,
          value: Number(r.count || 0),
          itemStyle: r.merged ? { color: t.gray } : r.itemStyle
        }))
      }
    ]
  }
})

function onClick(params) {
  const row = displayRows.value.find((r) => r.name === params.name)
  // 合并项没有业务身份，点了不筛选，避免"点了其他，却筛不出对应结果"
  if (!row || row.merged) return
  emit('item-click', { row, name: params.name, status: row.status, count: params.value })
}
</script>
