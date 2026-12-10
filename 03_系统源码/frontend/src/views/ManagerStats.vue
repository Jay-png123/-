<template>
  <el-card>
    <div class="bar">
      <div>
        <h3 class="title">学院统计</h3>
        <span class="sub">只统计授权学院范围内数据；导出与查询均留痕</span>
      </div>
      <div class="filters">
        <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD"
                        range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                        style="width:260px" @change="load" />
        <el-button :loading="loading" @click="load">查询</el-button>
        <el-button :loading="exporting" @click="onExport">导出 CSV</el-button>
      </div>
    </div>

    <el-result v-if="error" icon="error" title="统计数据加载失败" sub-title="网络或服务异常，请点击重试">
      <template #extra>
        <el-button type="primary" plain @click="load">重新加载</el-button>
      </template>
    </el-result>

    <div v-else class="cards">
      <div class="stat"><div class="num">{{ stats.total }}</div><div class="label">申请总数</div></div>
      <div class="stat"><div class="num">{{ formatTotalDays(stats.totalDays) }}</div><div class="label">总天数</div></div>
      <div class="stat"><div class="num">{{ stats.collegeIds?.length || 0 }}</div><div class="label">授权学院数</div></div>
    </div>

    <el-row :gutter="16">
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">状态分布</div>
          <el-table :data="stats.byStatus || []" size="small">
            <el-table-column label="状态">
              <template #default="{ row }">{{ statusLabel(row.name) }}</template>
            </el-table-column>
            <el-table-column prop="count" label="数量" width="80" />
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">假别分布</div>
          <el-table :data="stats.byType || []" size="small">
            <el-table-column prop="name" label="假别" />
            <el-table-column prop="count" label="数量" width="80" />
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">班级分布（前 50）</div>
          <el-table :data="stats.byClass || []" size="small">
            <el-table-column prop="name" label="班级" />
            <el-table-column prop="count" label="数量" width="80" />
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getStats, fetchExport } from '../api/admin'
import { saveBlob } from '../utils/download'
import { requestStatusLabel as statusLabel } from '../utils/leaveStatus'

const range = ref([])
const loading = ref(false)
const error = ref(false)
const exporting = ref(false)
const stats = reactive({ total: 0, totalDays: 0, collegeIds: [], byStatus: [], byType: [], byClass: [] })

/** 总天数：全天显示整数，半天折算后显示一位小数（如 0.5、1.5）。 */
function formatTotalDays(v) {
  if (v == null) return '—'
  return Number.isInteger(v) ? String(v) : v.toFixed(1)
}

function params() {
  return {
    from: range.value?.[0] || undefined,
    to: range.value?.[1] || undefined
  }
}

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await getStats(params())
    Object.assign(stats, res.data || {})
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

async function onExport() {
  exporting.value = true
  try {
    const blob = await fetchExport(params())
    saveBlob(blob, '请假统计.csv')
    ElMessage.success('导出已开始')
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.title { margin: 0; font-size: 18px; }
.sub { color: var(--app-text-3); font-size: 12px; }
.filters { display: flex; gap: 8px; }
.cards { display: flex; gap: 16px; margin-bottom: 16px; }
.stat { flex: 1; background: var(--app-surface); border: 1px solid var(--app-border-light); border-radius: 8px; padding: 16px; }
.num { font-size: 24px; font-weight: 700; }
.label { color: var(--app-text-3); font-size: 12px; margin-top: 4px; }
.panel-title { font-weight: 600; margin-bottom: 8px; }
</style>
