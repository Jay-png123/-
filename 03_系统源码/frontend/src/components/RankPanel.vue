<template>
  <!--
    排名面板：把「横向柱状图」包一层，专门处理两种情况——
    1. 只有 1 个对象：柱状图退化成一整块空白加一根柱子，没有比较意义，改成单值摘要；
    2. 对象多到画不下：只画前 N 名，但必须告诉用户"还有多少没画"，并提供全量表格。
    这样无论 1 个班还是 430 个班，面板都不会变成噪音。
  -->
  <div class="rank-panel">
    <div v-if="!rows.length" class="rank-empty">
      <EmptyState icon="DataLine" :title="`暂无可排名的${dimensionLabel}`"
                  :desc="emptyDesc || '当前筛选条件下没有请假记录。'" />
    </div>

    <div v-else-if="rows.length === 1" class="single">
      <div class="single__label">当前范围只有 1 个{{ dimensionLabel }}有请假记录</div>
      <div class="single__value">
        {{ rows[0].count }}<small>{{ unit }}</small>
      </div>
      <div class="single__name">{{ rows[0].name }}</div>
      <div class="single__hint">没有可比对象时，排名图没有信息量，这里直接给出数值。</div>
    </div>

    <template v-else>
      <RankBarChart :rows="rows" :id-field="idField" :top-n="topN" :height="height" :unit="unit"
                    :aria-label="ariaLabel" @item-click="onClick" />
      <div v-if="rows.length > topN" class="rank-foot">
        <span>共 <b>{{ rows.length }}</b> 个{{ dimensionLabel }}，图中为前 {{ topN }} 名，其余
          <b>{{ rows.length - topN }}</b> 个合计 {{ tailCount }} {{ unit }}</span>
        <button type="button" class="rank-more" @click="dialog = true">查看全部</button>
      </div>
    </template>

    <el-dialog v-model="dialog" :title="`全部${dimensionLabel}（${rows.length}）`" width="560px">
      <el-table :data="rows" size="small" max-height="440" @row-click="onRowClick">
        <el-table-column type="index" label="#" width="52" />
        <el-table-column prop="name" :label="dimensionLabel" min-width="160" show-overflow-tooltip />
        <el-table-column prop="count" :label="`人次（${unit}）`" width="120" align="right" sortable />
        <el-table-column label="占比" width="92" align="right">
          <template #default="{ row }">{{ pct(row.count) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import RankBarChart from './charts/RankBarChart.vue'
import EmptyState from './EmptyState.vue'

const props = defineProps({
  /** [{ <idField>, name, count }]，已按 count 降序 */
  rows: { type: Array, default: () => [] },
  idField: { type: String, default: 'classId' },
  topN: { type: Number, default: 10 },
  height: { type: String, default: '290px' },
  /** 维度的中文名，用于文案："共 60 个专业" */
  dimensionLabel: { type: String, default: '对象' },
  unit: { type: String, default: '人次' },
  ariaLabel: { type: String, default: '' },
  emptyDesc: { type: String, default: '' }
})
const emit = defineEmits(['item-click'])

const dialog = ref(false)
const total = computed(() => props.rows.reduce((s, r) => s + Number(r.count || 0), 0))
const tailCount = computed(() =>
  props.rows.slice(props.topN).reduce((s, r) => s + Number(r.count || 0), 0))

const pct = (v) => (total.value ? ((Number(v || 0) / total.value) * 100).toFixed(1) + '%' : '—')

function onClick(payload) {
  emit('item-click', payload)
}

function onRowClick(row) {
  if (row[props.idField] == null) return
  dialog.value = false
  emit('item-click', { row })
}
</script>

<style scoped>
.rank-panel { min-width: 0; }
.rank-empty { padding: 8px 0 4px; }

.single {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 200px;
  padding: 20px;
  border: 1px dashed var(--line);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  text-align: center;
}
.single__label { font-size: 13px; color: var(--ink-500); }
.single__value {
  font-size: 34px;
  font-weight: 700;
  letter-spacing: -.02em;
  color: var(--ink-900);
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}
.single__value small { font-size: 13px; font-weight: 500; color: var(--ink-500); margin-left: 4px; }
.single__name { font-size: 15px; font-weight: 600; color: var(--ink-800); }
.single__hint { font-size: 12.5px; color: var(--ink-400); margin-top: 2px; }

.rank-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding-top: 10px;
  margin-top: 2px;
  border-top: 1px solid var(--line-light);
  font-size: 12.5px;
  color: var(--ink-500);
}
.rank-foot b { color: var(--ink-800); font-weight: 650; }
.rank-more {
  margin-left: auto;
  border: 0;
  background: none;
  padding: 0;
  font: inherit;
  font-size: 13px;
  color: var(--brand-600);
  cursor: pointer;
  border-bottom: 1px dashed var(--brand-200);
}
.rank-more:hover { color: var(--brand-700); border-color: var(--brand-500); }
</style>
