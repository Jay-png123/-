<template>
  <el-card>
    <div class="bar">
      
      <div>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:170px; margin-right:8px" @change="load" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </el-empty>
    <el-empty v-else-if="!loading && !courses.length" description="你还没有配置课程，请联系管理员" />

    <el-card v-for="c in courses" :key="c.courseId" shadow="never"
             class="course-card" :class="{ 'is-conflict': conflictIds.has(c.courseId) }">
      <div class="course-head">
        <div>
          <span class="course-name">{{ c.name }}</span>
          <el-tag size="small" type="info" style="margin-left:8px">{{ c.code }}</el-tag>
          <el-tag size="small" :type="c.meetsToday ? 'success' : 'info'" style="margin-left:8px">
            {{ c.meetsToday ? '今天有课' : '今天无课' }}
          </el-tag>
          <el-tag v-if="conflictIds.has(c.courseId)" size="small" type="danger" style="margin-left:8px">
            时段冲突
          </el-tag>
        </div>
        <div class="hint">
          {{ c.className }} · 周{{ weekdayLabel(c.weekday) }} 第 {{ c.startPeriod }}-{{ c.endPeriod }} 节
          （{{ c.periods }} 节）<span v-if="c.classroom"> · {{ c.classroom }}</span>
          <span v-if="c.weeks"> · {{ c.weeks }}</span>
          · 选课 {{ c.studentCount }} 人 · 请假 {{ c.leavingStudents.length }} 人
        </div>
      </div>
      <p v-if="conflictIds.has(c.courseId)" class="conflict-tip">
        与 {{ conflictWith(c) }} 排在同一星期、相同节次，请注意调整课表。
      </p>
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
import { computed, onMounted, ref } from 'vue'
import { getTeacherSchedule } from '../api/duty'
import { fmtMinute, nowInput } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const loading = ref(false)
const error = ref(false)
const date = ref(nowInput().slice(0, 10))
const courses = ref([])
// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']
const weekdayLabel = (n) => weekdays[n] || n

/** 同一教师、同一星期、节次区间互相重叠的课程视为排课冲突。 */
const sameSlot = (a, b) =>
  a.weekday != null && a.weekday === b.weekday
    && a.startPeriod <= b.endPeriod && b.startPeriod <= a.endPeriod

const conflictIds = computed(() => {
  const set = new Set()
  const list = courses.value
  for (let i = 0; i < list.length; i++) {
    for (let j = i + 1; j < list.length; j++) {
      if (sameSlot(list[i], list[j])) {
        set.add(list[i].courseId)
        set.add(list[j].courseId)
      }
    }
  }
  return set
})

/** 与某门课同时段冲突的其他课程名，用于提示文案。 */
function conflictWith(c) {
  return courses.value
    .filter((o) => o.courseId !== c.courseId && sameSlot(c, o))
    .map((o) => o.name)
    .join('、')
}

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

function formatDays(row) {
  if (!row.periodSlot) return row.days == null ? '—' : `${row.days} 天`
  return '0.5 天'
}

async function load() {
  loading.value = true
  error.value = false
  const seq = ++loadSeq
  try {
    const res = await getTeacherSchedule(date.value)
    if (seq !== loadSeq) return
    courses.value = res.data?.courses || []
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
.bar { display: flex; justify-content: flex-end; align-items: center; margin-bottom: 16px; }
.hint { color: #6b7789; font-size: 12px; }
.course-card { margin-top: 12px; }
.course-card.is-conflict { border-color: var(--app-danger); }
.course-head { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 8px; flex-wrap: wrap; gap: 8px; }
.course-name { font-size: 16px; font-weight: 600; }
.conflict-tip { margin: 0 0 8px; font-size: 12px; color: var(--app-danger); }
</style>
