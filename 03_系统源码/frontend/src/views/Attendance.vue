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
        <el-select v-model="classFilter" placeholder="全部班级" clearable style="width: 160px">
          <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
        </el-select>
        <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width: 150px">
          <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
        </el-select>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="summary">
      <span>日期：<b>{{ date }}</b></span>
      <span>当天有效请假：<b>{{ filteredItems.length }}</b> 条</span>
    </div>

    <el-table :data="filteredItems" stripe v-loading="loading">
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
    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </el-empty>
  </el-card>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { getAttendanceLeaves } from '../api/duty'
import { fmtMinute, nowInput } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'
import { PERIOD_SLOTS } from '../utils/periodSlots'

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

const date = ref(nowInput().slice(0, 10))
const items = ref([])
const loading = ref(false)
const error = ref(false)
const classFilter = ref('')
const typeFilter = ref('')

const classOptions = computed(() => [...new Set(items.value.map((r) => r.className).filter(Boolean))])
const typeOptions = computed(() => [...new Set(items.value.map((r) => r.leaveTypeName).filter(Boolean))])

/** 纯前端本地筛选：班级、假别；后端已按职责班级范围返回，不改动接口。 */
const filteredItems = computed(() => items.value.filter((r) =>
  (!classFilter.value || r.className === classFilter.value)
  && (!typeFilter.value || r.leaveTypeName === typeFilter.value)))
// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

async function load() {
  loading.value = true
  error.value = false
  const seq = ++loadSeq
  try {
    const res = await getAttendanceLeaves(date.value)
    if (seq !== loadSeq) return
    items.value = res.data?.items || []
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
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
