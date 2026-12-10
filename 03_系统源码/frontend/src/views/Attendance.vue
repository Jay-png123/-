<template>
  <el-card>
    <div class="bar">
      <div>
        <h3 class="title">考勤查询</h3>
        <span class="sub">仅展示职责班级内的批准状态与有效时间，不展示原因和附件</span>
      </div>
      <div class="filters">
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:160px" @change="load" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="summary">
      <span>日期：<b>{{ date }}</b></span>
      <span>当天有效请假：<b>{{ items.length }}</b> 条</span>
    </div>

    <el-table :data="items" stripe v-loading="loading">
      <el-table-column prop="studentName" label="学生" width="110" />
      <el-table-column prop="studentNo" label="学号" width="130" />
      <el-table-column prop="className" label="班级" width="150" />
      <el-table-column prop="leaveTypeName" label="假别" width="90" />
      <el-table-column label="请假时段" min-width="180">
        <template #default="{ row }">{{ slotText(row) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loading && !items.length" description="当天职责班级内没有有效请假" :image-size="70" />
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { getAttendanceLeaves } from '../api/duty'
import { fmtTime, nowInput } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'

const periodSlots = {
  MORNING: { label: '上午', range: '08:20–12:00' },
  AFTERNOON: { label: '下午', range: '14:30–18:10' },
  EVENING: { label: '晚上', range: '19:00–22:30' }
}

function slotText(row) {
  const slot = periodSlots[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtTime(row.startTime)} ~ ${fmtTime(row.endTime)}`
}

const date = ref(nowInput().slice(0, 10))
const items = ref([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await getAttendanceLeaves(date.value)
    items.value = res.data?.items || []
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.title { margin: 0; font-size: 18px; }
.sub { color: var(--app-text-3); font-size: 12px; }
.filters { display: flex; gap: 8px; }
.summary { display: flex; gap: 24px; color: var(--app-text-2); font-size: 13px; margin-bottom: 12px; }
</style>
