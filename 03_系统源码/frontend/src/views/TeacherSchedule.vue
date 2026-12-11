<template>
  <el-card>
    <div class="bar">
      <div class="summary-text">
        <b>今天 {{ todayCourses.length }} 门课</b>
        <span v-if="todayLeavingCount"> · 共 {{ todayLeavingCount }} 人请假</span>
        <span v-else> · 暂无人请假</span>
      </div>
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

    <!-- 今天有课：时间轴列表 -->
    <div v-if="todayCourses.length" class="today-list">
      <el-card v-for="c in todayCourses" :key="c.courseId" shadow="never"
               class="course-card" :class="{ 'is-conflict': conflictIds.has(c.courseId) }">
        <div class="course-head">
          <div class="head-main">
            <span class="period">第 {{ c.startPeriod }}-{{ c.endPeriod }} 节</span>
            <div>
              <span class="course-name">{{ c.name }}</span>
              <el-tag size="small" type="info" style="margin-left:8px">{{ c.code }}</el-tag>
              <el-tag v-if="conflictIds.has(c.courseId)" size="small" type="danger" style="margin-left:8px">时段冲突</el-tag>
            </div>
            <div class="hint">{{ c.className }}<span v-if="c.classroom"> · {{ c.classroom }}</span></div>
          </div>
          <div class="leave-count">
            <span class="num">{{ c.leavingStudents.length }}<span class="total">/{{ c.studentCount }}</span></span>
            <span class="label">请假</span>
          </div>
        </div>
        <p v-if="conflictIds.has(c.courseId)" class="conflict-tip">
          与 {{ conflictWith(c) }} 排在同一星期、相同节次，请注意调整课表。
        </p>
        <el-table v-if="c.leavingStudents.length" :data="c.leavingStudents" size="small" border>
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
      </el-card>
    </div>

    <!-- 今天无课：折叠成一组，默认收起 -->
    <el-collapse v-if="otherCourses.length" class="other-group">
      <el-collapse-item :title="`今天无课（${otherCourses.length} 门）`" name="other">
        <div v-for="c in otherCourses" :key="c.courseId" class="other-row">
          <span class="course-name">{{ c.name }}</span>
          <span class="hint">周{{ weekdayLabel(c.weekday) }} 第 {{ c.startPeriod }}-{{ c.endPeriod }} 节</span>
          <span class="hint">{{ c.className }}</span>
        </div>
      </el-collapse-item>
    </el-collapse>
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

const todayCourses = computed(() => courses.value.filter((c) => c.meetsToday))
const otherCourses = computed(() => courses.value.filter((c) => !c.meetsToday))
const todayLeavingCount = computed(() =>
  todayCourses.value.reduce((s, c) => s + (c.leavingStudents?.length || 0), 0))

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
  const d = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${d} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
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
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; gap: 12px; flex-wrap: wrap; }
.summary-text { font-size: 14px; color: var(--app-text-2); }
.summary-text b { color: var(--app-text); }
.hint { color: #6b7789; font-size: 12px; }
.today-list { display: flex; flex-direction: column; gap: 12px; }
.course-card.is-conflict { border-color: var(--app-danger); }
.course-head { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.head-main { display: flex; flex-direction: column; gap: 4px; }
.period { color: var(--app-primary); font-size: 12px; font-weight: 600; }
.course-name { font-size: 16px; font-weight: 600; }
.leave-count { text-align: right; }
.leave-count .num { font-size: 24px; font-weight: 700; color: var(--app-text); }
.leave-count .total { font-size: 13px; color: var(--app-text-3); }
.leave-count .label { display: block; color: var(--app-text-3); font-size: 12px; }
.conflict-tip { margin: 8px 0 0; font-size: 12px; color: var(--app-danger); }
.other-group { margin-top: 16px; }
.other-row { display: flex; gap: 12px; align-items: center; padding: 8px 0; border-bottom: 1px solid var(--app-border-light); }
.other-row:last-child { border-bottom: none; }
</style>
