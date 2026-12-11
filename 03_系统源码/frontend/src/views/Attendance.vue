<template>
  <el-card class="board">
    <div class="bar">
      <div>
        <h3 class="title">考勤查询</h3>
        <span class="sub">按授权范围下钻到班级学生；仅展示履职状态，不含原因、去向与附件</span>
      </div>
      <div class="filters">
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:150px" @change="reloadAll" />
        <el-select v-model="majorId" placeholder="全部专业" clearable style="width:150px" @change="reloadClasses">
          <el-option v-for="m in filters.majors" :key="m.majorId" :label="m.name" :value="m.majorId" />
        </el-select>
        <el-select v-model="grade" placeholder="全部年级" clearable style="width:120px" @change="reloadClasses">
          <el-option v-for="g in filters.grades" :key="g" :label="g" :value="g" />
        </el-select>
        <el-input v-model="keyword" placeholder="班级关键字" clearable style="width:150px" @change="reloadClasses" />
        <el-button :loading="loading" @click="reloadAll">刷新</el-button>
      </div>
    </div>

    <div class="body">
      <aside class="class-list">
        <el-empty v-if="!loading && !classes.length" description="暂无职责班级" :image-size="60" />
        <div v-for="c in classes" :key="c.classId" class="class-item"
             :class="{ active: c.classId === activeClassId }" @click="select(c)">
          <div class="class-name">{{ c.name }}</div>
          <div class="meta">{{ c.majorName || '—' }} · {{ c.collegeName || '—' }} · {{ c.grade || '—' }}</div>
          <div class="counts">在册 {{ c.studentCount }} · 在假 {{ c.onLeaveCount }} · 待审 {{ c.pendingCount }}</div>
        </div>
      </aside>

      <section class="roster">
        <template v-if="rosterClass">
          <div class="roster-head">
            <div>
              <b>{{ rosterClass.name }}</b>
              <span class="summary">在册 {{ summary.studentCount }} · 在假 {{ summary.onLeave }} · 待审 {{ summary.pending }}</span>
            </div>
          </div>
          <el-table :data="students" stripe v-loading="studentsLoading">
            <el-table-column prop="name" label="学生" width="110" />
            <el-table-column prop="studentNo" label="学号" width="130" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="statusType(row.leaveStatus)">{{ statusLabel(row.leaveStatus) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="typeName" label="假别" width="90" />
            <el-table-column label="请假时段" min-width="200">
              <template #default="{ row }">{{ slotText(row) }}</template>
            </el-table-column>
            <el-table-column label="时长" width="80">
              <template #default="{ row }">{{ formatDays(row) }}</template>
            </el-table-column>
            <el-table-column prop="requestNo" label="单号" min-width="170" show-overflow-tooltip />
          </el-table>
          <el-empty v-if="!studentsLoading && !students.length" description="当前条件下无学生" :image-size="60" />
        </template>
        <el-empty v-else description="从左侧选择班级查看名册" :image-size="70" />
      </section>
    </div>
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { getAttendanceFilters, getAttendanceClasses } from '../api/duty'
import { scopeClassStudents } from '../api/scope'
import { fmtMinute, nowInput } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const date = ref(nowInput().slice(0, 10))
const majorId = ref(null)
const grade = ref('')
const keyword = ref('')
const filters = ref({ majors: [], grades: [] })
const classes = ref([])
const loading = ref(false)
const activeClassId = ref(null)
const rosterClass = ref(null)
const students = ref([])
const summary = ref({ studentCount: 0, onLeave: 0, pending: 0 })
const studentsLoading = ref(false)

let classSeq = 0
let studentSeq = 0

const statusLabel = (s) => ({ ON_LEAVE: '请假中', PENDING: '待审批', NONE: '在校' }[s] || '—')
const statusType = (s) => ({ ON_LEAVE: 'warning', PENDING: 'danger', NONE: 'success' }[s] || 'info')

function slotText(row) {
  if (!row.startTime) return '—'
  const slot = PERIOD_SLOTS[row.periodSlot]
  const d = row.startTime?.slice(0, 10) || '—'
  return slot ? `${d} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

function formatDays(row) {
  if (row.leaveStatus !== 'ON_LEAVE') return '—'
  return row.days == null ? '—' : `${row.days} 天`
}

async function loadFilters() {
  try {
    const res = await getAttendanceFilters()
    filters.value = res.data || { majors: [], grades: [] }
  } catch (e) {
    // 筛选项失败不阻断主列表
  }
}

async function loadClasses() {
  loading.value = true
  const seq = ++classSeq
  try {
    const res = await getAttendanceClasses({
      majorId: majorId.value || undefined,
      grade: grade.value || undefined,
      keyword: keyword.value || undefined,
      date: date.value
    })
    if (seq !== classSeq) return
    classes.value = res.data?.items || []
    if (activeClassId.value == null && classes.value.length) {
      select(classes.value[0])
    } else if (activeClassId.value != null && !classes.value.some((c) => c.classId === activeClassId.value)) {
      select(classes.value[0] || null)
    }
  } finally {
    if (seq === classSeq) loading.value = false
  }
}

async function loadStudents() {
  if (activeClassId.value == null) {
    students.value = []
    rosterClass.value = null
    return
  }
  studentsLoading.value = true
  const seq = ++studentSeq
  try {
    const res = await scopeClassStudents(activeClassId.value, { date: date.value })
    if (seq !== studentSeq) return
    rosterClass.value = res.data?.class || null
    students.value = res.data?.students || []
    summary.value = res.data?.summary || { studentCount: 0, onLeave: 0, pending: 0 }
  } finally {
    if (seq === studentSeq) studentsLoading.value = false
  }
}

function select(c) {
  if (!c) {
    activeClassId.value = null
    students.value = []
    rosterClass.value = null
    return
  }
  activeClassId.value = c.classId
  loadStudents()
}

function reloadClasses() {
  loadClasses()
}

function reloadAll() {
  loadClasses()
  if (activeClassId.value != null) loadStudents()
}

onMounted(() => {
  loadFilters()
  loadClasses()
})
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; gap: 12px; flex-wrap: wrap; }
.title { margin: 0; font-size: 18px; }
.sub { color: var(--app-text-3); font-size: 12px; }
.filters { display: flex; gap: 8px; flex-wrap: wrap; }
.body { display: grid; grid-template-columns: 320px minmax(0, 1fr); gap: 16px; align-items: start; }
.class-list { display: flex; flex-direction: column; gap: 10px; max-height: 640px; overflow-y: auto; }
.class-item { border: 1px solid var(--app-border); border-radius: var(--app-radius-sm); padding: 12px; cursor: pointer; background: var(--app-surface); }
.class-item.active { border-color: var(--app-primary); background: var(--app-primary-soft); }
.class-name { font-weight: 600; margin-bottom: 4px; }
.meta { color: var(--app-text-3); font-size: 12px; margin-bottom: 6px; }
.counts { color: var(--app-text-2); font-size: 12px; }
.roster { min-width: 0; }
.roster-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; gap: 12px; }
.summary { color: var(--app-text-2); font-size: 13px; margin-left: 10px; }
</style>
