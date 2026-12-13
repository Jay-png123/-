<template>
  <BaseChart :option="option" :height="height" :aria-label="ariaLabel" :empty="!displayRows.length" @item-click="onClick" />
</template>

<script setup>
import { computed } from 'vue'
import BaseChart from './BaseChart.vue'
import { useChartTheme } from '../../composables/useChartTheme'

const t = useChartTheme()

const props = defineProps({
  /** [{ idField 标识, name, count }]，后端已按 count 降序返回。 */
  rows: { type: Array, default: () => [] },
  /** 可下钻对象的主键字段名，如 classId / majorId。 */
  idField: { type: String, default: 'classId' },
  /** 展示前 N 名，其余汇总为“其他”。 */
  topN: { type: Number, default: 10 },
  height: { type: String, default: '300px' },
  /** 数值单位，随维度变化（人次 / 条 / 天），避免提示框里写死"条"。 */
  unit: { type: String, default: '条' },
  /** 图表文本替代标签。 */
  ariaLabel: { type: String, default: '' }
})
const emit = defineEmits(['item-click'])

/** 前 topN 保留身份，其余汇总为一条“其他”，避免尾部班级/专业身份暴露且不可下钻。 */
const aggregated = computed(() => {
  const head = props.rows.slice(0, props.topN)
  const tail = props.rows.slice(props.topN)
  const tailCount = tail.reduce((s, r) => s + Number(r.count || 0), 0)
  const list = head.map((r) => ({ ...r, aggregated: false }))
  if (tail.length > 0) {
    list.push({
      [props.idField]: null,
      name: `其他 ${tail.length} 个`,
      count: tailCount,
      aggregated: true
    })
  }
  return list
})

/** 横向柱逆序：ECharts y 轴自下而上排列，反转后第一名位于顶部。 */
const displayRows = computed(() => aggregated.value.slice().reverse())

const option = computed(() => {
  // computed 在模板里自动解包，在 option 的 JS 里必须显式 .value，否则 .map 报 not a function。
  const rows = displayRows.value
  return {
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' }, formatter: (ps) => {
      const p = ps[0]
      const row = rows[p.dataIndex]
      return `${row.name}：${row.count} ${props.unit}`
    } },
    grid: { left: 8, right: 24, top: 8, bottom: 8, containLabel: true },
    xAxis: {
      type: 'value',
      axisLabel: { color: t.text, fontSize: 11 },
      splitLine: { lineStyle: { color: t.split } }
    },
    yAxis: {
      type: 'category',
      data: rows.map((r) => r.name),
      axisLine: { lineStyle: { color: t.line } },
      axisTick: { show: false },
      axisLabel: {
        color: t.textStrong,
        fontSize: 12,
        width: 130,
        overflow: 'truncate'
      }
    },
    series: [
      {
        type: 'bar',
        data: rows.map((r) => ({
          value: Number(r.count || 0),
          itemStyle: { color: r.aggregated ? t.gray : t.brand, borderRadius: [0, 4, 4, 0] }
        })),
        barMaxWidth: 16,
        label: {
          show: true,
          position: 'right',
          color: t.text,
          fontSize: 11
        }
      }
    ]
  }
})

function onClick(params) {
  const row = displayRows.value[params.dataIndex]
  if (!row || row.aggregated || row[props.idField] == null) return
  emit('item-click', { row })
}
</script>
