<template>
  <div class="page-enter">
    <PageHeader title="学院统计" desc="只统计授权学院范围内数据；导出与个人下钻均留痕。">
      <template #actions>
        <el-button class="filters-toggle" @click="filtersOpen = !filtersOpen">筛选</el-button>
        <el-button :loading="exporting" @click="onExport">导出 CSV</el-button>
      </template>
    </PageHeader>

    <!-- 筛选：一行平铺，不再包一层卡片 -->
    <div class="filterbar filterbar--plain stats-filters" :class="{ open: filtersOpen }">
      <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD"
                      range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                      style="width:250px" @change="load" />
      <el-select v-model="scope.collegeId" placeholder="全部学院" clearable style="width:140px"
                 @change="onCollegeChange">
        <el-option v-for="c in collegeOptions" :key="c.collegeId" :label="c.name" :value="c.collegeId" />
      </el-select>
      <el-select v-model="scope.majorId" placeholder="全部专业" clearable style="width:150px"
                 :disabled="!majorOptions.length" @change="onMajorChange">
        <el-option v-for="m in majorOptions" :key="m.majorId" :label="m.name" :value="m.majorId" />
      </el-select>
      <el-select v-model="scope.classId" placeholder="全部班级" clearable style="width:160px"
                 :disabled="!classOptions.length">
        <el-option v-for="cl in classOptions" :key="cl.classId" :label="cl.name" :value="cl.classId" />
      </el-select>
      <el-select v-model="scope.leaveType" placeholder="全部假别" clearable style="width:120px">
        <el-option v-for="t in leaveTypeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="scope.status" placeholder="全部状态" clearable style="width:120px">
        <el-option v-for="s in statusOptions" :key="s" :label="requestStatusLabel(s)" :value="s" />
      </el-select>
      <el-button type="primary" plain :loading="loading" @click="load">查询</el-button>
      <el-button v-if="hasFilter" link @click="resetFilters">清除筛选</el-button>
    </div>

    <el-result v-if="error" icon="error" title="统计数据加载失败" sub-title="网络或服务异常，请点击重试">
      <template #extra>
        <el-button type="primary" plain @click="load">重新加载</el-button>
      </template>
    </el-result>

    <div v-else v-loading="loading" class="stack">
      <el-empty v-if="isEmptyResult" :description="hasFilter ? '当前筛选条件下暂无申请记录' : '当前区间暂无申请记录'"
                :image-size="64">
        <el-button type="primary" plain @click="resetFilters">查看全部</el-button>
      </el-empty>

      <template v-else>
        <MetricStrip :items="mainKpis" :columns="4" class="rise" />

        <!-- 次级指标：一行文字，替代第二排四张卡片 -->
        <div class="facts">
          <span class="fact"><b>{{ formatTotalDays(stats.totalDays) }}</b> 天累计请假</span>
          <span class="fact-sep" />
          <span class="fact"><b>{{ kpi.onLeave }}</b> 人当前在假</span>
          <span class="fact-sep" />
          <button type="button" class="fact fact-link" @click="toggleStatus('PENDING')">
            <b>{{ pendingCount }}</b> 件审批中
          </button>
          <span class="fact-sep" />
          <span class="fact">
            销假及时率 <b>{{ pctOf(kpi.onTimeRate) }}</b>
            <span class="fact-hint">{{ kpi.onTimeCount }} / {{ kpi.dueCount }} 条</span>
          </span>
        </div>

        <section class="panel rise" style="--i: 1">
          <header class="panel__head panel__head--plain">
            <div>
              <div class="panel__title">申请趋势</div>
              <div class="panel__desc">每日人次与请假天数</div>
            </div>
          </header>
          <div class="panel__body" style="padding-top: 0">
            <TrendChart :rows="trendRows" height="270px" aria-label="申请趋势：每日人次与天数折线柱状图" />
          </div>
        </section>

        <div class="chart-grid">
          <section class="panel rise" style="--i: 2">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">状态分布</div>
                <div class="panel__desc">点击扇区按状态筛选</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <DonutChart :rows="byStatusRows" center-label="状态" height="250px"
                          aria-label="请假状态分布环形图"
                          @item-click="onStatusClick" />
            </div>
          </section>
          <section class="panel rise" style="--i: 3">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">假别分布</div>
                <div class="panel__desc">点击扇区按假别筛选</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <DonutChart :rows="stats.byType || []" center-label="假别" height="250px"
                          aria-label="请假假别分布环形图"
                          @item-click="onTypeClick" />
            </div>
          </section>
        </div>

        <div class="chart-grid">
          <section class="panel rise" style="--i: 4">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">专业排名</div>
                <div class="panel__desc">点击柱子进入专业明细</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <RankBarChart :rows="byMajorRows" id-field="majorId" :top-n="10" height="290px"
                            aria-label="专业请假人次排名横向柱状图"
                            @item-click="onMajorClick" />
            </div>
          </section>
          <section class="panel rise" style="--i: 5">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">班级排名</div>
                <div class="panel__desc">点击柱子进入班级明细</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <RankBarChart :rows="byClassRows" id-field="classId" :top-n="10" height="290px"
                            aria-label="班级请假人次排名横向柱状图"
                            @item-click="onClassClick" />
            </div>
          </section>
        </div>

        <!-- 班级 × 假别热力图：一眼看出哪个班集中请哪种假；按假别筛选时后端返回空，卡片隐藏 -->
        <section v-if="heatmapRows.length" class="panel rise" style="--i: 6">
          <header class="panel__head panel__head--plain">
            <div>
              <div class="panel__title">班级 × 假别分布</div>
              <div class="panel__desc">颜色越深请假人次越多，用于发现班级级集中性请假</div>
            </div>
          </header>
          <div class="panel__body" style="padding-top: 0">
            <HeatmapChart :rows="heatmapRows" height="320px" aria-label="班级与假别交叉分布热力图" />
          </div>
        </section>
      </template>
    </div>

    <!-- 专业抽屉：专业 → 申请明细（履职字段） -->
    <el-drawer v-model="majorDrawer" title="专业明细" size="560px">
      <div class="crumb">
        <button type="button" class="crumb-link" @click="majorDrawer = false">总览</button>
        <span class="crumb-sep">/</span>
        <b>{{ currentMajor?.name || '—' }}</b>
      </div>
      <el-table :data="majorRequests" v-loading="majorLoading" size="small" @row-click="onRowOpenClass">
        <template #empty><EmptyState icon="DocumentChecked" title="该专业暂无申请记录" /></template>
        <el-table-column label="学生">
          <template #default="{ row }">
            <span :class="{ link: row.studentId != null }">{{ row.studentName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号" width="120" />
        <el-table-column label="班级" min-width="130">
          <template #default="{ row }">
            <span :class="{ link: row.classId != null }">{{ row.className }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="leaveTypeName" label="假别" width="80" />
        <el-table-column label="时段" min-width="150">
          <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusTag :status="row.status" size="small" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="84" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.classId != null" type="primary" text size="small"
                       @click="onRowOpenClass(row)">查看班级</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 班级抽屉：班级 → 学生名单 -->
    <el-drawer v-model="classDrawer" title="班级明细" size="560px">
      <div class="crumb">
        <button type="button" class="crumb-link" @click="classDrawer = false">{{ classBackName }}</button>
        <span class="crumb-sep">/</span>
        <b>{{ currentClass?.name || '—' }}</b>
      </div>
      <el-table :data="classRequests" v-loading="requestsLoading" size="small" @row-click="openStudent">
        <template #empty><EmptyState icon="DocumentChecked" title="该班级暂无申请记录" /></template>
        <el-table-column label="学生">
          <template #default="{ row }">
            <span :class="{ link: row.studentId != null }">{{ row.studentName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号" width="120" />
        <el-table-column prop="leaveTypeName" label="假别" width="80" />
        <el-table-column label="时段" min-width="150">
          <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusTag :status="row.status" size="small" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="84" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.studentId != null" type="primary" text size="small"
                       @click="openStudent(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 个人受限弹窗：班级/专业 → 学生聚合 -->
    <el-dialog v-model="studentDialog" title="学生请假聚合" width="420px">
      <div v-if="studentDetail" class="detail">
        <div class="detail-row"><span>申请次数</span><b>{{ studentDetail.times }}</b></div>
        <div class="detail-row"><span>累计天数</span><b>{{ formatTotalDays(studentDetail.totalDays) }}</b></div>
        <div class="detail-row"><span>最近一次</span><b>{{ fmtMinute(studentDetail.lastTime) }}</b></div>
        <el-table :data="studentDetail.byType || []" size="small" class="type-break">
          <el-table-column prop="name" label="假别" />
          <el-table-column prop="count" label="次数" width="80" align="right" />
        </el-table>
        <div class="detail-tip">仅展示聚合信息，不含请假原因、去向与附件。</div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import { ElMessage } from 'element-plus'
import {
  getStats, fetchExport, statsRequests, statsStudent, statsOrgTree
} from '../api/admin'
import { listTypes } from '../api/leave'
import { saveBlob } from '../utils/download'
import { fmtMinute } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { REQUEST_STATUS, requestStatusLabel, requestStatusColor } from '../utils/leaveStatus'
import TrendChart from '../components/charts/TrendChart.vue'
import DonutChart from '../components/charts/DonutChart.vue'
import RankBarChart from '../components/charts/RankBarChart.vue'
import HeatmapChart from '../components/charts/HeatmapChart.vue'
import StatusTag from '../components/StatusTag.vue'
import MetricStrip from '../components/MetricStrip.vue'
import EmptyState from '../components/EmptyState.vue'

const dayKey = (d) => {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}
/** 默认趋势区间：近 30 天（含今天），避免演示数据集中在一天时 X 轴只剩一根柱。 */
function defaultRange() {
  const from = new Date()
  from.setDate(from.getDate() - 29)
  return [dayKey(from), dayKey(new Date())]
}
const range = ref(defaultRange())
const loading = ref(false)
const error = ref(false)
/** 移动端筛选区折叠开关：大屏常显，小屏通过页头「筛选」按钮展开。 */
const filtersOpen = ref(false)
const exporting = ref(false)

/** 全局层级筛选：学院 → 专业 → 班级，外加假别、状态。 */
const scope = reactive({ collegeId: null, majorId: null, classId: null, leaveType: null, status: null })

const tree = ref([])
const leaveTypes = ref([])

const stats = reactive({ total: 0, totalDays: 0, byStatus: [], byType: [], byMajor: [], byClass: [], trend: [], heatmap: [] })
const kpi = reactive({ studentCount: 0, onLeave: 0, leaveRate: null, avgApproveHours: null, onTimeRate: null, onTimeCount: 0, dueCount: 0 })

/** 无申请结果：非加载、非报错且申请总数为 0，用于空区间兜底提示。 */
const isEmptyResult = computed(() => !error.value && !loading.value && Number(stats.total || 0) === 0)
/** 当前是否带层级/假别/状态筛选（日期区间不算附加筛选）。 */
const hasFilter = computed(() => !!(scope.collegeId || scope.majorId || scope.classId || scope.leaveType || scope.status))

/** 趋势按当前日期区间补全无数据日期（0 人次 / 0 天），避免 X 轴只显示有单的一天。 */
const trendRows = computed(() => {
  const raw = stats.trend || []
  const [from, to] = range.value || []
  if (!from || !to) return raw
  const cur = new Date(`${from}T00:00:00`)
  const end = new Date(`${to}T00:00:00`)
  if (Number.isNaN(cur) || Number.isNaN(end)) return raw
  // 区间超过 366 天不逐日补骨架，避免超长区间生成上千个刻度；回退为后端聚合结果。
  const spanDays = Math.round((end.getTime() - cur.getTime()) / 86400000)
  if (spanDays > 366) return raw
  const byDay = {}
  raw.forEach((r) => { if (r.day) byDay[String(r.day).slice(0, 10)] = r })
  const rows = []
  while (cur <= end) {
    const key = dayKey(cur)
    const hit = byDay[key]
    rows.push({ day: key, count: Number(hit?.count || 0), days: Number(hit?.days || 0) })
    cur.setDate(cur.getDate() + 1)
  }
  return rows
})

const statusOptions = Object.keys(REQUEST_STATUS)
const leaveTypeOptions = computed(() => leaveTypes.value.map((t) => t.name).filter(Boolean))

// ---------- 组织级联选项 ----------
const collegeOptions = computed(() => tree.value || [])
const majorOptions = computed(() => {
  const college = collegeOptions.value.find((c) => c.collegeId === scope.collegeId)
  return college?.children || []
})
const classOptions = computed(() => {
  const major = majorOptions.value.find((m) => m.majorId === scope.majorId)
  return major?.children || []
})

function onCollegeChange() {
  scope.majorId = null
  scope.classId = null
}
function onMajorChange() {
  scope.classId = null
}

// ---------- 图表数据适配 ----------
const byMajorRows = computed(() =>
  (stats.byMajor || []).map((r) => ({ majorId: r.majorId, name: r.name, count: r.count })))
const byClassRows = computed(() =>
  (stats.byClass || []).map((r) => ({
    classId: r.classId,
    name: r.className || r.name,
    count: r.count
  })))

/** 热力图数据：班级 × 假别交叉计数（按假别筛选时后端返回空数组，卡片随之隐藏）。 */
const heatmapRows = computed(() => stats.heatmap || [])

/** 状态环图：name 出中文文案，color 取语义色，status 保留原始状态码供点击筛选。 */
const byStatusRows = computed(() => (stats.byStatus || []).map((r) => ({
  status: r.name,
  name: requestStatusLabel(r.name),
  count: r.count,
  itemStyle: { color: requestStatusColor(r.name) }
})))

const pendingCount = computed(() => (stats.byStatus || [])
  .filter((i) => i.name === 'PENDING').reduce((s, i) => s + (i.count || 0), 0))

function fmtHours(h) {
  if (h == null) return '—'
  return h < 1 ? Math.max(1, Math.round(h * 60)) + ' 分钟' : h.toFixed(1) + ' 小时'
}
function pctOf(v) {
  return v == null ? '—' : (v * 100).toFixed(1) + '%'
}
/** 总天数：全天显示整数，半天折算后显示一位小数（如 0.5、1.5）。 */
function formatTotalDays(v) {
  if (v == null) return '—'
  return Number.isInteger(v) ? String(v) : v.toFixed(1)
}

/** 主 KPI：4 项核心指标，横向一条；其余指标在下方文字带里。 */
const mainKpis = computed(() => [
  { key: 'total', label: '申请总数', value: stats.total, unit: '人次', hint: '所选区间内提交', tone: 'brand' },
  { key: 'students', label: '在册学生', value: kpi.studentCount, unit: '人', hint: '授权范围内', tone: 'brand' },
  { key: 'leaveRate', label: '请假率', value: pctOf(kpi.leaveRate), hint: '人次 ÷ 在册学生', tone: 'violet' },
  { key: 'approveHours', label: '审批时效', value: fmtHours(kpi.avgApproveHours), hint: '提交 → 末级通过', tone: 'warning' }
])

// ---------- 请求参数 ----------
function params() {
  return {
    from: range.value?.[0] || undefined,
    to: range.value?.[1] || undefined,
    collegeId: scope.collegeId || undefined,
    majorId: scope.majorId || undefined,
    classId: scope.classId || undefined,
    leaveType: scope.leaveType || undefined,
    status: scope.status || undefined
  }
}
/** 抽屉明细只带日期区间，层级身份由抽屉入参决定，避免与总览筛选互相污染。 */
function baseRange() {
  return { from: range.value?.[0] || undefined, to: range.value?.[1] || undefined }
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

async function loadTree() {
  try {
    const res = await statsOrgTree()
    tree.value = res.data?.tree || []
  } catch (e) {
    tree.value = []
  }
}

async function loadTypes() {
  try {
    // 公共假别字典接口，MANAGER/ADMIN 均可访问；不使用 /admin/leave-types（仅管理员）。
    const res = await listTypes()
    leaveTypes.value = res.data || []
  } catch (e) {
    leaveTypes.value = []
  }
}

function resetFilters() {
  scope.collegeId = null
  scope.majorId = null
  scope.classId = null
  scope.leaveType = null
  scope.status = null
  range.value = defaultRange()
  load()
}

// ---------- 图表点击：筛选 / 下钻 ----------
function toggleStatus(status) {
  scope.status = scope.status === status ? null : status
  load()
}
function onStatusClick({ status }) {
  if (status) toggleStatus(status)
}
function onTypeClick({ name }) {
  scope.leaveType = scope.leaveType === name ? null : name
  load()
}

// ---------- 专业抽屉 ----------
const majorDrawer = ref(false)
const currentMajor = ref(null)
const majorRequests = ref([])
const majorLoading = ref(false)

async function onMajorClick({ row }) {
  currentMajor.value = row
  majorDrawer.value = true
  majorLoading.value = true
  try {
    const res = await statsRequests({ majorId: row.majorId, ...baseRange(), size: 100 })
    majorRequests.value = res.data?.items || []
  } finally {
    majorLoading.value = false
  }
}

// ---------- 班级抽屉 ----------
const classDrawer = ref(false)
const currentClass = ref(null)
const classRequests = ref([])
const requestsLoading = ref(false)
const classBackName = ref('总览')

async function openClass(row, backName = '总览') {
  currentClass.value = row
  classBackName.value = backName
  classDrawer.value = true
  requestsLoading.value = true
  try {
    const res = await statsRequests({ classId: row.classId, ...baseRange(), size: 100 })
    classRequests.value = res.data?.items || []
  } finally {
    requestsLoading.value = false
  }
}
function onClassClick({ row }) {
  openClass(row, '总览')
}
/** 专业抽屉内点班级行：进入班级抽屉，面包屑回退到该专业。 */
function onRowOpenClass(row) {
  if (row.classId == null) return
  openClass({ classId: row.classId, name: row.className }, currentMajor.value?.name || '总览')
}

// ---------- 个人下钻 ----------
const studentDialog = ref(false)
const studentDetail = ref(null)

async function openStudent(row) {
  if (row.studentId == null) return
  studentDialog.value = true
  studentDetail.value = null
  try {
    const res = await statsStudent(row.studentId, baseRange())
    studentDetail.value = res.data || {}
  } finally {
    // 个人聚合加载态沿用弹窗内占位，不额外加 loading 遮罩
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

onMounted(() => {
  loadTree()
  loadTypes()
  load()
})
</script>

<style scoped>
.stats-filters { margin-bottom: 16px; }

/* 次级指标：一行文字，弱于指标条但比卡片轻 */
.facts {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: -6px;
  font-size: 12.5px;
  color: var(--ink-500);
}
.fact b { color: var(--ink-800); font-weight: 650; font-variant-numeric: tabular-nums; }
.fact-sep { width: 1px; height: 11px; background: var(--line); }
.fact-hint { color: var(--ink-400); font-size: 11.5px; }
.fact-link {
  border: 0;
  background: none;
  padding: 0;
  font: inherit;
  color: var(--ink-500);
  cursor: pointer;
  border-bottom: 1px dashed var(--ink-300);
  transition: color var(--dur) var(--ease), border-color var(--dur) var(--ease);
}
.fact-link:hover { color: var(--brand-600); border-color: var(--brand-500); }

.chart-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }

.filters-toggle { display: none; }
.link { color: var(--brand-600); cursor: pointer; }
.crumb { margin-bottom: 12px; color: var(--ink-500); font-size: 13px; }
.crumb-link { cursor: pointer; color: var(--brand-600); background: none; border: none; padding: 0; font: inherit; }
.crumb-link:focus-visible { outline: 2px solid var(--brand-500); outline-offset: 2px; border-radius: 4px; }
.crumb-sep { margin: 0 6px; }
.detail-row { display: flex; justify-content: space-between; padding: 8px 0; font-size: 14px; }
.type-break { margin-top: 12px; }
.detail-tip { margin-top: 12px; color: var(--ink-500); font-size: 12px; }

@media (max-width: 1100px) {
  .chart-grid { grid-template-columns: 1fr; }
}
@media (max-width: 768px) {
  .stats-filters { display: none; }
  .stats-filters.open { display: flex; }
  .filters-toggle { display: inline-flex; }
  .stats-filters :deep(.el-date-editor),
  .stats-filters :deep(.el-select) { width: 100% !important; }
}
</style>
