<template>
  <div class="page-enter">
    <PageHeader title="我的课程">
      <template #actions>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:160px" @change="load" />
        <el-button :loading="loading" @click="load">
          <el-icon><Refresh /></el-icon>刷新
        </el-button>
      </template>
    </PageHeader>

    <div class="stack">
      <div v-if="!loading && !error" class="summary-line">
        <span>{{ dateLabel }} <b>{{ todayCourses.length }}</b> 门课</span>
        <span class="dot">·</span>
        <span>请假 <b>{{ todayLeavingCount }}</b> 人次</span>
      </div>

      <section class="panel">
        <header class="panel__head">
          <div>
            <div class="panel__title">{{ dateLabel }}课程</div>
          </div>
        </header>

        <div v-loading="loading">
          <EmptyState v-if="!loading && error" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
            <el-button type="primary" plain @click="load">重新加载</el-button>
          </EmptyState>
          <EmptyState
            v-else-if="!loading && !courses.length"
            icon="Reading"
            title="你还没有配置课程"
            desc="请联系管理员在课表中登记课程后再查看。"
          />
          <EmptyState
            v-else-if="!loading && !todayCourses.length"
            icon="Sunny"
            :title="`${dateLabel}没有课`"
          />

          <div v-else class="rows">
            <article v-for="c in todayCourses" :key="c.courseId" class="course">
              <button type="button" class="row-item is-hoverable course-row" @click="toggle(c.courseId)">
                <span class="period-chip">第 {{ c.startPeriod }}-{{ c.endPeriod }} 节</span>
                <div class="row-item__main">
                  <div class="row-item__title">
                    {{ c.name }}
                    <span class="course-code">{{ c.code }}</span>
                    <el-tag v-if="conflictIds.has(c.courseId)" size="small" type="danger">时段冲突</el-tag>
                  </div>
                  <div class="row-item__meta">
                    <span>{{ c.className }}</span>
                    <template v-if="c.classroom">
                      <span class="dot">·</span><span>{{ c.classroom }}</span>
                    </template>
                    <template v-if="conflictIds.has(c.courseId)">
                      <span class="dot">·</span>
                      <span class="conflict">与 {{ conflictWith(c) }} 同节次</span>
                    </template>
                  </div>
                </div>
                <div class="row-item__side">
                  <span class="leave-count">
                    <b>{{ c.leavingStudents.length }}</b><span>/{{ c.studentCount }}</span> 请假
                  </span>
                  <el-icon class="chevron" :class="{ 'is-open': expanded.has(c.courseId) }"><ArrowDown /></el-icon>
                </div>
              </button>

              <Transition name="view-fade">
                <div v-if="expanded.has(c.courseId)" class="course-detail">
                  <el-table v-if="c.leavingStudents.length" :data="c.leavingStudents" size="small">
                    <el-table-column prop="studentName" label="学生" width="110" />
                    <el-table-column prop="studentNo" label="学号" width="130" />
                    <el-table-column prop="typeName" label="假别" width="86" />
                    <el-table-column label="请假时间" min-width="200">
                      <template #default="{ row }">{{ slotText(row) }}</template>
                    </el-table-column>
                    <el-table-column label="时长" width="80">
                      <template #default="{ row }">{{ formatDays(row) }}</template>
                    </el-table-column>
                    <el-table-column prop="requestNo" label="单号" min-width="170" show-overflow-tooltip />
                  </el-table>
                  <p v-else class="course-empty">这门课今天没有学生请假。</p>
                </div>
              </Transition>
            </article>
          </div>
        </div>
      </section>

      <!-- 今天无课：默认收起，避免占位 -->
      <section v-if="otherCourses.length" class="panel">
        <button type="button" class="collapse-head" @click="showOthers = !showOthers">
          <span class="panel__title">今天无课（{{ otherCourses.length }} 门）</span>
          <el-icon class="chevron" :class="{ 'is-open': showOthers }"><ArrowDown /></el-icon>
        </button>
        <Transition name="view-fade">
          <div v-if="showOthers" class="rows">
            <div v-for="c in otherCourses" :key="c.courseId" class="row-item">
              <div class="row-item__main">
                <div class="row-item__title">{{ c.name }}</div>
                <div class="row-item__meta">
                  <span>周{{ weekdayLabel(c.weekday) }} 第 {{ c.startPeriod }}-{{ c.endPeriod }} 节</span>
                  <span class="dot">·</span><span>{{ c.className }}</span>
                </div>
              </div>
            </div>
          </div>
        </Transition>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import EmptyState from '../components/EmptyState.vue'
import { getTeacherSchedule } from '../api/duty'
import { nowInput } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'

const loading = ref(false)
const error = ref(false)
const today = nowInput().slice(0, 10)
const date = ref(today)
const dateLabel = computed(() => !date.value || date.value === today ? '今天' : date.value)
const courses = ref([])
const showOthers = ref(false)
/** 展开的课程 ID：默认展开有请假学生的课，无请假的保持收起。 */
const expanded = ref(new Set())
// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']
const weekdayLabel = (n) => weekdays[n] || n

const todayCourses = computed(() => courses.value.filter((c) => c.meetsToday))
const otherCourses = computed(() => courses.value.filter((c) => !c.meetsToday))
const todayLeavingCount = computed(() =>
  todayCourses.value.reduce((s, c) => s + (c.leavingStudents?.length || 0), 0))

function toggle(id) {
  const next = new Set(expanded.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expanded.value = next
}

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

/**
 * 与某门课同时段冲突的其他课程：按“课程 + 教学班”去重后展示，
 * 最多列 2 个，其余汇总成“等 N 个教学班”，避免同一门课名重复一串看不出冲突对象。
 */
function conflictWith(c) {
  const uniq = new Map()
  for (const o of courses.value) {
    if (o.courseId === c.courseId || !sameSlot(c, o)) continue
    uniq.set(`${o.name}|${o.className || ''}|${o.code || ''}`, o)
  }
  const list = [...uniq.values()]
  if (!list.length) return ''
  const shown = list.slice(0, 2).map((o) => (o.className ? `${o.name}（${o.className}）` : o.name))
  return list.length > shown.length
    ? `${shown.join('、')} 等 ${list.length} 个教学班`
    : shown.join('、')
}

function slotText(row) { return formatLeaveRange(row) }

async function load() {
  loading.value = true
  error.value = false
  const seq = ++loadSeq
  try {
    const res = await getTeacherSchedule(date.value)
    if (seq !== loadSeq) return
    courses.value = res.data?.courses || []
    // 默认展开当天有请假学生的课程
    expanded.value = new Set(
      courses.value.filter((c) => c.meetsToday && c.leavingStudents?.length).map((c) => c.courseId)
    )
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
.summary-line { display: flex; align-items: center; gap: 6px; font-size: 13px; color: var(--ink-600); }
.summary-line b { color: var(--ink-900); font-weight: 650; }
.dot { color: var(--ink-300); }

.period-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 76px;
  height: 24px;
  padding: 0 8px;
  border-radius: 7px;
  background: var(--bg-subtle);
  color: var(--ink-600);
  font-size: 12.5px;
  font-weight: 600;
  flex: none;
}

.course-row { width: 100%; border: 0; background: transparent; font-family: inherit; text-align: left; }
.course-code { font-size: 12px; color: var(--ink-400); font-family: var(--font-num); }
.conflict { color: var(--danger); }

.leave-count { font-size: 13px; color: var(--ink-500); white-space: nowrap; }
.leave-count b { font-size: 16px; font-weight: 700; color: var(--ink-900); font-variant-numeric: tabular-nums; }

.chevron { color: var(--ink-300); font-size: 13px; transition: transform var(--dur) var(--ease); }
.chevron.is-open { transform: rotate(180deg); }

.course-detail { padding: 0 20px 16px 110px; }
.course-empty { margin: 0; padding: 10px 0; font-size: 13.5px; color: var(--ink-400); }

.collapse-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 14px 20px;
  border: 0;
  background: transparent;
  font-family: inherit;
  cursor: pointer;
}
.collapse-head:hover { background: var(--bg-subtle); }

@media (max-width: 900px) {
  .course-detail { padding-left: 20px; }
  .period-chip { min-width: 64px; }
}
</style>
