<template>
  <el-card>
    <div class="bar">
      
      <div>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:170px; margin-right:8px" @change="load" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-empty v-if="!loading && !courses.length" description="你还没有配置课程，请联系管理员" />

    <el-card v-for="c in courses" :key="c.courseId" shadow="never" class="course-card">
      <div class="course-head">
        <div>
          <span class="course-name">{{ c.name }}</span>
          <el-tag size="small" type="info" style="margin-left:8px">{{ c.code }}</el-tag>
          <el-tag size="small" :type="c.meetsToday ? 'success' : 'info'" style="margin-left:8px">
            {{ c.meetsToday ? '今天有课' : '今天无课' }}
          </el-tag>
        </div>
        <div class="hint">
          {{ c.className }} · 周{{ weekdayLabel(c.weekday) }} 第 {{ c.startPeriod }}-{{ c.endPeriod }} 节
          （{{ c.periods }} 节）<span v-if="c.classroom"> · {{ c.classroom }}</span>
          <span v-if="c.weeks"> · {{ c.weeks }}</span>
          · 选课 {{ c.studentCount }} 人 · 请假 {{ c.leavingStudents.length }} 人
        </div>
      </div>
      <el-table :data="c.leavingStudents" size="small" border>
        <el-table-column prop="studentName" label="学生" width="110" />
        <el-table-column prop="studentNo" label="学号" width="130" />
        <el-table-column prop="typeName" label="假别" width="90" />
        <el-table-column label="请假时间" min-width="220">
          <template #default="{ row }">{{ slotText(row) }}</template>
        </el-table-column>
        <el-table-column label="时长" width="80">
          <template #default="{ row }">{{ formatDays(row) }}</template>
        </el-table-column>
        <el-table-column prop="requestNo" label="单号" min-width="180" show-overflow-tooltip />
      </el-table>
      <el-empty v-if="!c.leavingStudents.length" description="本课程当天无人请假" :image-size="60" />
    </el-card>
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { getTeacherSchedule } from '../api/duty'
import { fmtTime, nowInput } from '../utils/format'

const loading = ref(false)
const date = ref(nowInput().slice(0, 10))
const courses = ref([])
const week = ref(0)

const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']
const weekdayLabel = (n) => weekdays[n] || n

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

function formatDays(row) {
  if (!row.periodSlot) return row.days == null ? '—' : `${row.days} 天`
  return '0.5 天'
}

async function load() {
  loading.value = true
  try {
    const res = await getTeacherSchedule(date.value)
    courses.value = res.data?.courses || []
    week.value = res.data?.week || 0
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: flex-end; align-items: center; margin-bottom: 16px; }
.hint { color: #909399; font-size: 12px; }
.course-card { margin-top: 12px; }
.course-head { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 8px; flex-wrap: wrap; gap: 8px; }
.course-name { font-size: 16px; font-weight: 600; }
</style>
