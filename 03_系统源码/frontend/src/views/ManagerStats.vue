<template>
  <el-card>
    <div class="bar">
      <div>
        <h3 class="title">学院统计</h3>
        <span class="sub">只统计授权学院范围内数据；导出与个人下钻均留痕</span>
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
      <div class="stat"><div class="num">{{ stats.total }}</div><div class="label">申请总数（人次）</div></div>
      <div class="stat"><div class="num">{{ formatTotalDays(stats.totalDays) }}</div><div class="label">总天数</div></div>
      <div class="stat"><div class="num">{{ kpi.studentCount }}</div><div class="label">在册学生数</div></div>
      <div class="stat"><div class="num">{{ kpi.onLeave }}</div><div class="label">当前在假</div></div>
      <div class="stat">
        <div class="num">{{ pctOf(kpi.leaveRate) }}</div>
        <div class="label">请假率</div>
        <div class="hint-s">人次 ÷ 在册学生</div>
      </div>
      <div class="stat">
        <div class="num">{{ fmtHours(kpi.avgApproveHours) }}</div>
        <div class="label">审批时效</div>
        <div class="hint-s">提交 → 末级通过</div>
      </div>
      <div class="stat">
        <div class="num">{{ pctOf(kpi.onTimeRate) }}</div>
        <div class="label">销假及时率</div>
        <div class="hint-s">{{ kpi.onTimeCount }} / {{ kpi.dueCount }} 条</div>
      </div>
      <div class="stat"><div class="num">{{ pendingCount }}</div><div class="label">审批中</div></div>
    </div>

    <el-card shadow="never" class="panel trend-panel">
      <div class="panel-title">申请趋势（按日）</div>
      <div v-if="trend.length" class="trend-chart">
        <div v-for="t in trend" :key="t.day" class="trend-col" :title="`${t.day}：${t.count} 条`">
          <div class="trend-bar" :style="{ height: barHeight(t.count) }"></div>
          <div class="trend-day">{{ shortDay(t.day) }}</div>
        </div>
      </div>
      <el-empty v-else description="所选区间内暂无申请记录" :image-size="60" />
    </el-card>

    <el-row :gutter="16">
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">状态分布</div>
          <el-table :data="stats.byStatus || []" size="small">
            <el-table-column label="状态">
              <template #default="{ row }">{{ statusLabel(row.name) }}</template>
            </el-table-column>
            <el-table-column prop="count" label="数量" width="70" />
            <el-table-column label="占比">
              <template #default="{ row }">
                <div class="bar-track"><div class="bar-fill" :style="{ width: pct(row.count, statusMax) }"></div></div>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">假别分布</div>
          <el-table :data="stats.byType || []" size="small">
            <el-table-column prop="name" label="假别" />
            <el-table-column prop="count" label="数量" width="70" />
            <el-table-column label="占比">
              <template #default="{ row }">
                <div class="bar-track"><div class="bar-fill" :style="{ width: pct(row.count, typeMax) }"></div></div>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never" class="panel">
          <div class="panel-title">班级分布（点班级下钻）</div>
          <el-table :data="stats.byClass || []" size="small" @row-click="openClass">
            <el-table-column label="班级">
              <template #default="{ row }">
                <span :class="{ link: row.classId != null }">{{ row.name }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="count" label="数量" width="70" />
            <el-table-column label="占比">
              <template #default="{ row }">
                <div class="bar-track"><div class="bar-fill" :style="{ width: pct(row.count, classMax) }"></div></div>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <!-- 班级明细抽屉：总览 → 班级 -->
    <el-drawer v-model="classDrawer" title="班级明细" size="560px">
      <div class="crumb">班级分布 / <b>{{ currentClass?.name || '—' }}</b></div>
      <el-table :data="classRequests" v-loading="requestsLoading" size="small" @row-click="openStudent">
        <el-table-column label="学生">
          <template #default="{ row }">
            <span :class="{ link: row.studentId != null }">{{ row.studentName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号" width="120" />
        <el-table-column prop="leaveTypeName" label="假别" width="80" />
        <el-table-column label="时段" min-width="150">
          <template #default="{ row }">{{ fmtMinute(row.startTime) }} ~ {{ fmtMinute(row.endTime) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!requestsLoading && !classRequests.length" description="该班级暂无申请记录" :image-size="60" />
    </el-drawer>

    <!-- 个人受限弹窗：班级 → 学生聚合 -->
    <el-dialog v-model="studentDialog" title="学生请假聚合" width="420px">
      <div v-if="studentDetail" class="detail">
        <div class="detail-row"><span>申请次数</span><b>{{ studentDetail.times }}</b></div>
        <div class="detail-row"><span>累计天数</span><b>{{ formatTotalDays(studentDetail.totalDays) }}</b></div>
        <div class="detail-row"><span>最近一次</span><b>{{ fmtMinute(studentDetail.lastTime) }}</b></div>
        <el-table :data="studentDetail.byType || []" size="small" class="type-break">
          <el-table-column prop="name" label="假别" />
          <el-table-column prop="count" label="次数" width="80" />
        </el-table>
        <div class="detail-tip">仅展示聚合信息，不含请假原因、去向与附件。</div>
      </div>
    </el-dialog>
  </el-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getStats, fetchExport, statsRequests, statsStudent } from '../api/admin'
import { saveBlob } from '../utils/download'
import { fmtMinute } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'

const range = ref([])
const loading = ref(false)
const error = ref(false)
const exporting = ref(false)
const stats = reactive({ total: 0, totalDays: 0, byStatus: [], byType: [], byClass: [], trend: [] })
const kpi = reactive({ studentCount: 0, onLeave: 0, leaveRate: null, avgApproveHours: null, onTimeRate: null, onTimeCount: 0, dueCount: 0 })
/** 比率按两位小数百分比展示；无分母时显示占位符，不显示 0%。 */
/** 不足 1 小时按分钟展示，避免 0.0 小时看起来像没算出来。 */
function fmtHours(h) {
  if (h == null) return '—'
  return h < 1 ? Math.max(1, Math.round(h * 60)) + ' 分钟' : h.toFixed(1) + ' 小时'
}
function pctOf(v) {
  return v == null ? '—' : (v * 100).toFixed(1) + '%'
}

// 班级下钻
const classDrawer = ref(false)
const currentClass = ref(null)
const classRequests = ref([])
const requestsLoading = ref(false)

// 个人下钻
const studentDialog = ref(false)
const studentDetail = ref(null)
const studentLoading = ref(false)

const maxOf = (list) => Math.max(1, ...(list || []).map((i) => i.count || 0))
const statusMax = computed(() => maxOf(stats.byStatus))
const typeMax = computed(() => maxOf(stats.byType))
const classMax = computed(() => maxOf(stats.byClass))
const pct = (count, max) => `${Math.round(((count || 0) / max) * 100)}%`

const pendingCount = computed(() => (stats.byStatus || [])
  .filter((i) => i.name === 'PENDING').reduce((s, i) => s + (i.count || 0), 0))
const onLeaveCount = computed(() => (stats.byStatus || [])
  .filter((i) => ['APPROVED', 'ON_LEAVE'].includes(i.name)).reduce((s, i) => s + (i.count || 0), 0))

// ---------- 按日趋势（纯 CSS 柱状，不引入图表库） ----------
const trend = computed(() => stats.trend || [])
const trendMax = computed(() => Math.max(1, ...trend.value.map((i) => i.count || 0)))
const barHeight = (count) => `${Math.max(4, Math.round(((count || 0) / trendMax.value) * 100))}%`
const shortDay = (d) => (d ? String(d).slice(5) : '')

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
      Object.assign(kpi, res.data?.kpi || {})
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

async function openClass(row) {
  if (row.classId == null) return
  currentClass.value = row
  classDrawer.value = true
  requestsLoading.value = true
  try {
    const res = await statsRequests({ classId: row.classId, ...params(), size: 100 })
    classRequests.value = res.data?.items || []
  } finally {
    requestsLoading.value = false
  }
}

async function openStudent(row) {
  if (row.studentId == null) return
  studentDialog.value = true
  studentDetail.value = null
  studentLoading.value = true
  try {
    const res = await statsStudent(row.studentId, params())
    studentDetail.value = res.data || {}
  } finally {
    studentLoading.value = false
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
.cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(172px, 1fr)); gap: 12px; margin-bottom: 16px; }
.stat { flex: 1; background: var(--app-surface); border: 1px solid var(--app-border-light); border-radius: 8px; padding: 16px; }
.num { font-size: 24px; font-weight: 700; }
.label { color: var(--app-text-3); font-size: 12px; margin-top: 4px; }
.hint-s { color: var(--app-text-3); font-size: 11px; margin-top: 2px; }
.panel-title { font-weight: 600; margin-bottom: 8px; }
.bar-track { width: 100%; height: 8px; background: #f5f7fa; border-radius: 4px; overflow: hidden; }
.bar-fill { height: 100%; background: var(--app-primary); border-radius: 4px; }
.link { color: var(--app-primary); cursor: pointer; }
.crumb { margin-bottom: 12px; color: var(--app-text-3); font-size: 13px; }
.detail-row { display: flex; justify-content: space-between; padding: 8px 0; font-size: 14px; }
.type-break { margin-top: 12px; }
.detail-tip { margin-top: 12px; color: var(--app-text-3); font-size: 12px; }

/* ---------- 按日趋势柱状 ---------- */
.trend-panel { margin-bottom: 16px; }
.trend-chart { display: flex; align-items: flex-end; gap: 6px; overflow-x: auto; height: 160px; padding-top: 12px; }
.trend-col { display: flex; flex-direction: column; align-items: center; justify-content: flex-end; flex: 0 0 28px; height: 100%; gap: 4px; }
.trend-bar { width: 100%; max-width: 22px; min-height: 4px; background: var(--app-primary); border-radius: 4px 4px 0 0; }
.trend-day { font-size: 11px; color: var(--app-text-3); white-space: nowrap; }
</style>
