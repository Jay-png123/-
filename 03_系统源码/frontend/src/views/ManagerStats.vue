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

    <div class="cards">
      <div class="stat"><div class="num">{{ stats.total }}</div><div class="label">申请总数</div></div>
      <div class="stat"><div class="num">{{ stats.totalDays }}</div><div class="label">总天数</div></div>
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
const exporting = ref(false)
const stats = reactive({ total: 0, totalDays: 0, collegeIds: [], byStatus: [], byType: [], byClass: [] })

function params() {
  return {
    from: range.value?.[0] || undefined,
    to: range.value?.[1] || undefined
  }
}

async function load() {
  loading.value = true
  try {
    const res = await getStats(params())
    Object.assign(stats, res.data || {})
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
