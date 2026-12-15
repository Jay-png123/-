<template>
  <div class="page-enter">
    <PageHeader title="学院统计">
      <template #actions>
        <el-button class="filters-toggle" @click="filtersOpen = !filtersOpen">筛选</el-button>
        <el-button :loading="exporting" :disabled="loading || error || !appliedParams" @click="onExport">导出 CSV</el-button>
      </template>
    </PageHeader>

    <!-- 筛选：一行平铺，不再包一层卡片；选完即查，不需要再点"查询" -->
    <div class="filterbar filterbar--plain stats-filters" :class="{ open: filtersOpen }">
      <!-- 时间维度给的是"周/月/本学期"这类管理视角的区间，而不是让老师自己算起止日期 -->
      <el-radio-group v-model="preset" class="preset" aria-label="统计区间">
        <el-radio-button value="WEEK">近一周</el-radio-button>
        <el-radio-button value="MONTH">近一月</el-radio-button>
        <el-radio-button value="TERM">本学期</el-radio-button>
        <el-radio-button value="CUSTOM">自定义</el-radio-button>
      </el-radio-group>
      <el-date-picker v-if="preset === 'CUSTOM'" v-model="range" type="daterange" value-format="YYYY-MM-DD"
                      range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                      style="width:250px" @change="load" />
      <!-- 只有一所学院时下拉没有可比对象，直接不渲染，避免"选了没变化"的错觉 -->
      <el-select v-if="collegeOptions.length > 1" v-model="scope.collegeId" placeholder="全部学院" clearable
                 style="width:140px" @change="onCollegeChange">
        <el-option v-for="c in collegeOptions" :key="c.collegeId" :label="c.name" :value="c.collegeId" />
      </el-select>
      <el-select v-model="scope.majorId" placeholder="全部专业" clearable style="width:150px"
                 :disabled="!majorOptions.length" @change="onMajorChange">
        <el-option v-for="m in majorOptions" :key="m.majorId" :label="m.name" :value="m.majorId" />
      </el-select>
      <el-select v-model="scope.classId" placeholder="全部班级" clearable style="width:160px"
                 :disabled="!classOptions.length" @change="load">
        <el-option v-for="cl in classOptions" :key="cl.classId" :label="cl.name" :value="cl.classId" />
      </el-select>
      <el-select v-model="scope.leaveType" placeholder="全部假别" clearable style="width:120px" @change="load">
        <el-option v-for="t in leaveTypeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="scope.status" placeholder="全部状态" clearable style="width:120px" @change="load">
        <el-option v-for="s in statusOptions" :key="s" :label="requestStatusLabel(s)" :value="s" />
      </el-select>
      <el-button link :loading="loading" @click="load">刷新</el-button>
      <el-button v-if="hasFilter" link @click="resetFilters">清除筛选</el-button>
    </div>
    <p v-if="compare" class="ui-meta compare-note">
      <template v-if="compare.total === 0 && compare.totalDays === 0">
        上一周期（{{ compare.from }} 至 {{ compare.to }}）没有申请记录，暂无可比数据。
      </template>
      <template v-else>
        与上一周期（{{ compare.from }} 至 {{ compare.to }}）相比：申请
        <b :class="diffClass(compare.totalDiff)">{{ diffText(compare.totalDiff, '人次') }}</b>，
        天数 <b :class="diffClass(compare.daysDiff)">{{ diffText(compare.daysDiff, '天') }}</b>
      </template>
    </p>

    <el-result v-if="error" icon="error" title="统计数据加载失败" sub-title="网络或服务异常，请点击重试">
      <template #extra>
        <el-button type="primary" plain @click="load">重新加载</el-button>
      </template>
    </el-result>

    <div v-else v-loading="loading" class="stack">
      <el-empty v-if="isEmptyResult" :description="appliedHasFilter ? '当前筛选条件下暂无申请记录' : '当前区间暂无申请记录'"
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
            累计销假及时率 <b>{{ pctOf(kpi.onTimeRate) }}</b>
            <span class="fact-hint">{{ kpi.onTimeCount }} / {{ kpi.dueCount }} 条</span>
          </span>
        </div>

        <section class="panel rise" style="--i: 1">
          <header class="panel__head panel__head--plain">
            <div>
              <div class="panel__title">申请趋势</div>
              <div class="panel__desc">每日人次与请假天数{{ trendGranularity === 'day' ? '' : `（区间较长，已按${trendGranularity === 'week' ? '周' : '月'}汇总）` }}</div>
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

        <!--
          排名区：维度跟着作用域走，而不是写死"专业 + 班级"。
          全校 → 学院 + 专业；单学院 → 专业 + 班级；单专业 → 班级；单班级 → 交给下方关注名单。
          这样任何规模下，一张图的对象数都被控制在可读区间，且每一步都能继续下钻。
        -->
        <div v-if="rankPrimary" class="chart-grid" :class="{ 'is-single': !rankSecondary }">
          <section class="panel rise" style="--i: 4">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">{{ rankPrimary.dim }}排名</div>
                <div class="panel__desc">{{ rankPrimary.desc }}</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <RankPanel :rows="rankPrimary.rows" :id-field="rankPrimary.idField" :top-n="rankPrimary.topN"
                         :dimension-label="rankPrimary.dim" unit="人次" :height="rankPrimary.height"
                         :aria-label="`${rankPrimary.dim}请假人次排名`"
                         :empty-desc="`当前筛选下没有${rankPrimary.dim}级申请记录`"
                         @item-click="onRankClick(rankPrimary, $event)" />
            </div>
          </section>

          <section v-if="rankSecondary" class="panel rise" style="--i: 5">
            <header class="panel__head panel__head--plain">
              <div>
                <div class="panel__title">{{ rankSecondary.dim }}排名</div>
                <div class="panel__desc">{{ rankSecondary.desc }}</div>
              </div>
            </header>
            <div class="panel__body" style="padding-top: 0">
              <RankPanel :rows="rankSecondary.rows" :id-field="rankSecondary.idField" :top-n="rankSecondary.topN"
                         :dimension-label="rankSecondary.dim" unit="人次" :height="rankSecondary.height"
                         :aria-label="`${rankSecondary.dim}请假人次排名`"
                         :empty-desc="`当前筛选下没有${rankSecondary.dim}级申请记录`"
                         @item-click="onRankClick(rankSecondary, $event)" />
            </div>
          </section>
        </div>

        <!-- 热力图：行维度同样跟着作用域收敛，避免 400 个班挤成马赛克 -->
        <section v-if="heatmap.show" class="panel rise" style="--i: 6">
          <header class="panel__head panel__head--plain">
            <div>
              <div class="panel__title">{{ heatmap.rowLabel }} × 假别分布</div>
              <div class="panel__desc">{{ heatmap.desc }}</div>
            </div>
          </header>
          <div class="panel__body" style="padding-top: 0">
            <HeatmapChart :rows="heatmap.rows" :row-id-field="heatmap.rowIdField"
                          :row-name-field="heatmap.rowNameField" :row-label="heatmap.rowLabel"
                          :max-rows="heatmap.maxRows" height="320px"
                          :aria-label="`${heatmap.rowLabel}与假别交叉分布热力图`" />
          </div>
        </section>

        <!--
          关注名单：老师侧的排查入口。
          学生自己看"比班均多几天"没有行动价值，老师需要的是"谁值得谈一次话、凭什么"，
          所以这里给的是可解释的信号而不是百分位。
        -->
        <section class="panel rise" style="--i: 7">
          <header class="panel__head">
            <div>
              <div class="panel__title">重点关注学生</div>
              <div class="panel__desc">按申请提交时间查看关注提示；点「查看依据」核对记录，提示不代表违规。</div>
            </div>
            <div class="panel__actions">
              <el-button link type="primary" :loading="attentionLoading" @click="loadAttention">刷新</el-button>
            </div>
          </header>

          <div class="attn-summary">
            <span class="attn-num"><b>{{ attention.high }}</b> 人建议核实</span>
            <span class="fact-sep" />
            <span class="attn-num"><b>{{ attention.watch }}</b> 人需要留意</span>
            <span class="fact-sep" />
            <span class="attn-num">
              共 <b>{{ attention.hit }}</b> 人命中，
              区间内 <b>{{ attention.totalStudents }}</b> 名学生有申请记录
            </span>
            <span class="fact-sep" />
            <span class="attn-signals">
              <span v-for="s in attention.bySignal" :key="s.code" class="attn-chip">
                {{ s.label }} {{ s.count }}
              </span>
              <span v-if="!attention.bySignal.length" class="attn-none">没有命中任何异常模式</span>
            </span>
          </div>

          <el-table :data="attention.items" v-loading="attentionLoading" size="small"
                    row-class-name="is-clickable" @row-click="openAttention">
            <template #empty>
              <EmptyState icon="CircleCheck" title="没有需要关注的学生"
                          desc="当前区间内没有学生出现异常请假模式。" />
            </template>
            <el-table-column label="学生" min-width="140">
              <template #default="{ row }">
                <span class="cell-name">{{ row.name }}</span>
                <span class="cell-sub">{{ row.studentNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="className" label="班级" min-width="140" show-overflow-tooltip />
            <el-table-column prop="times" label="次数" width="72" align="right" sortable />
            <el-table-column prop="days" label="天数" width="76" align="right" sortable>
              <template #default="{ row }">{{ formatTotalDays(row.days) }}</template>
            </el-table-column>
            <el-table-column label="关注依据" min-width="260">
              <template #default="{ row }">
                <el-tooltip v-for="s in row.signals" :key="s.code" :content="s.reason" placement="top">
                  <el-tag size="small" :type="row.attention === 'HIGH' ? 'danger' : 'warning'" class="sig">
                    {{ s.label }}
                  </el-tag>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column label="最近申请" width="118">
              <template #default="{ row }">{{ fmtMinute(row.lastTime) }}</template>
            </el-table-column>
            <el-table-column label="" width="100">
              <template #default="{ row }"><el-button link type="primary" @click.stop="openAttention(row)">查看依据</el-button></template>
            </el-table-column>
          </el-table>
          <!-- 命中人数可能远多于首屏条数：不把"没显示出来"当成"没问题"，同时给出收窄范围的动作 -->
          <div v-if="attention.hit > attention.items.length" class="attn-more">
            共 {{ attention.hit }} 人命中，此处按关注程度列出前 {{ attention.items.length }} 人，
            其余 {{ attention.hit - attention.items.length }} 人可收窄上方学院 / 专业 / 班级范围后查看。
          </div>
        </section>
      </template>
    </div>

    <!-- 关注学生详情：为什么被标出来 + 他自己的申请记录 -->
    <el-drawer v-model="attnDrawer" size="min(100%, 600px)" :with-header="false" class="attn-drawer">
      <template v-if="attnRow">
        <header class="attn-head">
          <el-avatar :size="40" class="attn-avatar">{{ (attnRow.name || '?').slice(0, 1) }}</el-avatar>
          <div class="attn-who">
            <div class="attn-name">
              {{ attnRow.name }}
              <el-tag size="small" :type="attnRow.attention === 'HIGH' ? 'danger' : 'warning'">
                {{ attnRow.attention === 'HIGH' ? '建议核实' : '需要留意' }}
              </el-tag>
            </div>
            <div class="attn-meta">{{ attnRow.studentNo }} · {{ attnRow.className }}</div>
          </div>
          <button class="attn-close" type="button" aria-label="关闭" @click="attnDrawer = false">
            <el-icon><Close /></el-icon>
          </button>
        </header>

        <div class="attn-body">
          <div class="attn-stats">
            <div class="attn-stat"><b>{{ attnRow.times }}</b><span>申请次数</span></div>
            <div class="attn-stat"><b>{{ formatTotalDays(attnRow.days) }}</b><span>累计天数</span></div>
            <div class="attn-stat"><b>{{ attnRow.periods }}</b><span>请假节数</span></div>
            <div class="attn-stat"><b>{{ formatTotalDays(attnRow.maxDays) }}</b><span>单次最长</span></div>
          </div>

          <section class="attn-block">
            <div class="attn-block__title">
              关注依据
              <span class="attn-block__hint">每条都对应可核实的现象，不是打分</span>
            </div>
            <ul class="sig-list">
              <li v-for="s in attnRow.signals" :key="s.code">
                <span class="sig-name">{{ s.label }}</span>
                <span class="sig-reason">{{ s.reason }}</span>
              </li>
            </ul>
          </section>

          <section class="attn-block" v-if="attnRow.classBaseline">
            <div class="attn-block__title">与同班相比</div>
            <template v-if="attnRow.classBaseline.peers >= 5">
              <p class="attn-block__hint">参照 {{ attnRow.classBaseline.peers }} 名有申请记录的同班学生（含该生）。</p>
              <div class="base-grid">
                <div><span>申请次数</span><b>该生 {{ attnRow.times }} 次 / 班均 {{ attnRow.classBaseline.avgTimes }} 次</b></div>
                <div><span>累计天数</span><b>该生 {{ formatTotalDays(attnRow.days) }} 天 / 班均 {{ attnRow.classBaseline.avgDays }} 天</b></div>
              </div>
            </template>
            <p v-else class="attn-block__hint">同班有申请记录不足 5 人，不用班均判断是否偏多。</p>
          </section>

          <section class="attn-block">
            <div class="attn-block__title">
              申请记录
              <span class="attn-block__hint">不含请假原因、去向与附件</span>
            </div>
            <el-table :data="attnRequests" v-loading="attnLoading" size="small">
              <template #empty><EmptyState icon="Document" title="区间内没有申请记录" /></template>
              <el-table-column prop="leaveTypeName" label="假别" width="76" />
              <el-table-column label="时段" min-width="150">
                <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
              </el-table-column>
              <el-table-column label="天数" width="66" align="right">
                <template #default="{ row }">{{ formatTotalDays(row.durationDays) }}</template>
              </el-table-column>
              <el-table-column label="状态" width="92">
                <template #default="{ row }"><StatusTag :status="row.status" size="small" /></template>
              </el-table-column>
            </el-table>
          </section>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import { ElMessage } from 'element-plus'
import {
  getStats, fetchExport, statsRequests, statsOrgTree, statsAttention
} from '../api/admin'
import { listTypes } from '../api/leave'
import { saveBlob } from '../utils/download'
import { fmtMinute } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { REQUEST_STATUS, requestStatusLabel, requestStatusColor } from '../utils/leaveStatus'
import TrendChart from '../components/charts/TrendChart.vue'
import DonutChart from '../components/charts/DonutChart.vue'
import HeatmapChart from '../components/charts/HeatmapChart.vue'
import RankPanel from '../components/RankPanel.vue'
import StatusTag from '../components/StatusTag.vue'
import MetricStrip from '../components/MetricStrip.vue'
import EmptyState from '../components/EmptyState.vue'

const dayKey = (d) => {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}
/** 默认区间：近一月（含今天）。预设改动后由 presetRange 统一反算，避免两处口径不一致。 */
const range = ref(presetRange('MONTH'))
/**
 * 统计区间预设：管理视角习惯说"这周 / 这个月 / 本学期"，而不是自己算起止日期。
 * CUSTOM 时用日期选择器；其余三档由 presetRange 反算 range。
 */
const preset = ref('MONTH')
const loading = ref(false)
const error = ref(false)
/** 移动端筛选区折叠开关：大屏常显，小屏通过页头「筛选」按钮展开。 */
const filtersOpen = ref(false)
const exporting = ref(false)
const appliedParams = ref(null)
let statsSeq = 0

/** 预设区间：近一周=含今天 7 天，近一月=含今天 30 天，本学期=秋季 9/1 或春季 2/15 起到今天。 */
function presetRange(p) {
  const today = new Date()
  if (p === 'WEEK' || p === 'MONTH') {
    const from = new Date()
    from.setDate(from.getDate() - (p === 'WEEK' ? 6 : 29))
    return [dayKey(from), dayKey(today)]
  }
  const y = today.getFullYear()
  const start = today.getMonth() + 1 >= 8 ? new Date(y, 8, 1) : new Date(y, 1, 15)
  return [dayKey(start), dayKey(today)]
}

watch(preset, (p) => {
  if (p === 'CUSTOM') return
  range.value = presetRange(p)
  load()
})

/** 全局层级筛选：学院 → 专业 → 班级，外加假别、状态。 */
const scope = reactive({ collegeId: null, majorId: null, classId: null, leaveType: null, status: null })

const tree = ref([])
const leaveTypes = ref([])

const stats = reactive({
  total: 0, totalDays: 0, byStatus: [], byType: [], byCollege: [], byMajor: [], byClass: [],
  trend: [], heatmap: [], heatmapMajor: []
})
const kpi = reactive({ studentCount: 0, onLeave: 0, leaveRate: null, avgApproveHours: null, onTimeRate: null, onTimeCount: 0, dueCount: 0 })
/** 上一等长周期的对比值（后端算好）：只用于一行"比上期多/少"的说明。 */
const compare = ref(null)
/** 环比文案：0 写"持平"，避免"+0 人次"这种读起来像没算出来的写法。 */
function diffText(v, unit) {
  const n = Number(v || 0)
  if (n === 0) return '持平'
  return `${n > 0 ? '+' : ''}${n} ${unit}`
}
function diffClass(v) {
  const n = Number(v || 0)
  if (n === 0) return 'is-flat'
  return n > 0 ? 'is-up' : 'is-down'
}

/** 无申请结果：非加载、非报错且申请总数为 0，用于空区间兜底提示。 */
const isEmptyResult = computed(() => !error.value && !loading.value && Number(stats.total || 0) === 0)
/** 当前是否带层级/假别/状态筛选（日期区间不算附加筛选）。 */
const hasFilter = computed(() => !!(scope.collegeId || scope.majorId || scope.classId || scope.leaveType || scope.status))
const appliedHasFilter = computed(() => {
  const { collegeId, majorId, classId, leaveType, status } = appliedParams.value || {}
  return !!(collegeId || majorId || classId || leaveType || status)
})

/**
 * 当前作用域：决定排名与热力图该用哪个维度。
 * 图表维度写死是上一版的根因——全校视角下 60 个专业混在一个榜单里，前 10 名常常同属一个学院。
 */
const scopeDepth = computed(() => {
  const { classId, majorId, collegeId } = appliedParams.value || {}
  return classId ? 'CLASS' : majorId ? 'MAJOR' : collegeId ? 'COLLEGE' : 'SCHOOL'
})

// ---------- 趋势：区间长时按周/月汇总 ----------
const trendGranularity = computed(() => {
  const { from, to } = appliedParams.value || {}
  if (!from || !to) return 'day'
  const span = Math.round((new Date(`${to}T00:00:00`) - new Date(`${from}T00:00:00`)) / 86400000)
  if (span > 365) return 'month'
  return span > 62 ? 'week' : 'day'
})

/**
 * 趋势按当前日期区间补全无数据日期（0 人次 / 0 天），避免 X 轴只显示有单的一天；
 * 区间超过 62 天按周、超过 365 天按月汇总，否则 365 根柱子只会糊成一片。
 */
const trendRows = computed(() => {
  const raw = stats.trend || []
  const { from, to } = appliedParams.value || {}
  if (!from || !to) return raw
  const cur = new Date(`${from}T00:00:00`)
  const end = new Date(`${to}T00:00:00`)
  if (Number.isNaN(cur) || Number.isNaN(end)) return raw
  const spanDays = Math.round((end.getTime() - cur.getTime()) / 86400000)
  if (spanDays > 366) return raw
  const byDay = {}
  raw.forEach((r) => { if (r.day) byDay[String(r.day).slice(0, 10)] = r })
  const daily = []
  while (cur <= end) {
    const key = dayKey(cur)
    const hit = byDay[key]
    daily.push({ day: key, count: Number(hit?.count || 0), days: Number(hit?.days || 0) })
    cur.setDate(cur.getDate() + 1)
  }
  if (trendGranularity.value === 'day') return daily

  const size = trendGranularity.value === 'week' ? 7 : 30
  const buckets = []
  for (let i = 0; i < daily.length; i += size) {
    const chunk = daily.slice(i, i + size)
    buckets.push({
      day: chunk[0].day,
      count: chunk.reduce((s, d) => s + d.count, 0),
      days: Math.round(chunk.reduce((s, d) => s + d.days, 0) * 10) / 10
    })
  }
  return buckets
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
  load()
}
function onMajorChange() {
  scope.classId = null
  load()
}

// ---------- 排名数据：维度跟随作用域 ----------
const byCollegeRows = computed(() =>
  (stats.byCollege || []).map((r) => ({ collegeId: r.collegeId, name: r.name, count: r.count })))
const byMajorRows = computed(() =>
  (stats.byMajor || []).map((r) => ({ majorId: r.majorId, name: r.name, count: r.count })))
const byClassRows = computed(() =>
  (stats.byClass || []).map((r) => ({
    classId: r.classId,
    name: r.className || r.name,
    count: r.count
  })))

const rankPrimary = computed(() => {
  if (scopeDepth.value === 'SCHOOL') {
    return {
      level: 'COLLEGE', dim: '学院', idField: 'collegeId', rows: byCollegeRows.value,
      topN: 10, height: '290px', desc: '点击柱子查看该学院的专业分布'
    }
  }
  if (scopeDepth.value === 'COLLEGE') {
    return {
      level: 'MAJOR', dim: '专业', idField: 'majorId', rows: byMajorRows.value,
      topN: 12, height: '290px', desc: '点击柱子进入专业明细'
    }
  }
  if (scopeDepth.value === 'MAJOR') {
    return {
      level: 'CLASS', dim: '班级', idField: 'classId', rows: byClassRows.value,
      topN: 12, height: '290px', desc: '点击柱子进入班级明细'
    }
  }
  // 单班级：排名没有比较对象，交给下方"重点关注学生"
  return null
})

const rankSecondary = computed(() => {
  if (scopeDepth.value === 'SCHOOL') {
    return {
      level: 'MAJOR', dim: '专业', idField: 'majorId', rows: byMajorRows.value,
      topN: 10, height: '290px', desc: '全校专业横向对比，点击进入专业明细'
    }
  }
  if (scopeDepth.value === 'COLLEGE') {
    return {
      level: 'CLASS', dim: '班级', idField: 'classId', rows: byClassRows.value,
      topN: 10, height: '290px', desc: '点击柱子进入班级明细'
    }
  }
  return null
})

/** 热力图：全校/学院看"专业 × 假别"，专业/班级看"班级 × 假别"。 */
const heatmap = computed(() => {
  const majorRows = stats.heatmapMajor || []
  const classRows = stats.heatmap || []
  const countRows = (rows, key) => new Set(rows.map((r) => r[key])).size
  const useMajor = (scopeDepth.value === 'SCHOOL' || scopeDepth.value === 'COLLEGE')
    && countRows(majorRows, 'majorId') >= 2
  const rows = useMajor ? majorRows : classRows
  const distinct = useMajor ? countRows(majorRows, 'majorId') : countRows(classRows, 'classId')
  // 只有一行或一列时热力图等价于一根柱/一个格子，没有交叉信息，直接隐藏
  const show = rows.length > 0 && distinct >= 2 && new Set(rows.map((r) => r.typeName)).size >= 2
  return {
    show,
    rows,
    rowIdField: useMajor ? 'majorId' : 'classId',
    rowNameField: useMajor ? 'majorName' : 'className',
    rowLabel: useMajor ? '专业' : '班级',
    maxRows: 12,
    desc: useMajor
      ? '颜色越深请假人次越多，用于发现专业级的集中性请假'
      : '颜色越深请假人次越多，用于发现班级级集中性请假'
  }
})

/** 从组织树反查上级：点排名柱子下钻时要把上层筛选一起带上，否则下拉框会和数据不一致。 */
function collegeOfMajor(majorId) {
  const hit = tree.value.find((c) => (c.children || []).some((m) => m.majorId === majorId))
  return hit ? hit.collegeId : null
}
function locateClass(classId) {
  for (const c of tree.value) {
    for (const m of c.children || []) {
      if ((m.children || []).some((k) => k.classId === classId)) {
        return { collegeId: c.collegeId, majorId: m.majorId }
      }
    }
  }
  return {}
}

function onRankClick(def, payload) {
  const row = payload?.row
  if (!row) return
  if (def.level === 'COLLEGE' && row.collegeId != null) {
    scope.collegeId = row.collegeId
    scope.majorId = null
    scope.classId = null
    load()
  } else if (def.level === 'MAJOR' && row.majorId != null) {
    scope.collegeId = collegeOfMajor(row.majorId) || scope.collegeId
    scope.majorId = row.majorId
    scope.classId = null
    load()
  } else if (def.level === 'CLASS' && row.classId != null) {
    const loc = locateClass(row.classId)
    scope.collegeId = loc.collegeId || scope.collegeId
    scope.majorId = loc.majorId || scope.majorId
    scope.classId = row.classId
    load()
  }
}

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
  return Number.isInteger(Number(v)) ? String(v) : Number(v).toFixed(1)
}

/** 主 KPI：4 项核心指标，横向一条；其余指标在下方文字带里。 */
const mainKpis = computed(() => [
  { key: 'total', label: '申请总数', value: stats.total, unit: '人次', hint: '所选区间内提交', tone: 'brand' },
  { key: 'students', label: '在册学生', value: kpi.studentCount, unit: '人', hint: '所选组织范围', tone: 'brand' },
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
  return { from: appliedParams.value?.from, to: appliedParams.value?.to }
}

async function load() {
  const seq = ++statsSeq
  const query = params()
  loading.value = true
  error.value = false
  try {
    const res = await getStats(query)
    if (seq !== statsSeq) return
    appliedParams.value = query
    Object.assign(stats, res.data || {})
    Object.assign(kpi, res.data?.kpi || {})
    compare.value = res.data?.compare || null
    loadAttention(query, seq)
  } catch {
    if (seq === statsSeq) error.value = true
  } finally {
    if (seq === statsSeq) loading.value = false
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
  preset.value = 'MONTH'
  range.value = presetRange('MONTH')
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

// ---------- 关注名单 ----------
const attention = reactive({ hit: 0, high: 0, watch: 0, totalStudents: 0, bySignal: [], items: [] })
const attentionLoading = ref(false)
const attnDrawer = ref(false)
const attnRow = ref(null)
const attnRequests = ref([])
const attnLoading = ref(false)

async function loadAttention({ from, to, collegeId, majorId, classId }, seq) {
  attentionLoading.value = true
  Object.assign(attention, { hit: 0, high: 0, watch: 0, totalStudents: 0, bySignal: [], items: [] })
  try {
    const res = await statsAttention({ from, to, collegeId, majorId, classId, limit: 20 })
    if (seq === statsSeq) Object.assign(attention, res.data || {})
  } catch { /* 总览仍可查看。 */ }
  finally {
    if (seq === statsSeq) attentionLoading.value = false
  }
}

async function openAttention(row) {
  attnRow.value = row
  attnDrawer.value = true
  attnRequests.value = []
  attnLoading.value = true
  try {
    const res = await statsRequests({ studentId: row.studentId, ...baseRange(), size: 100 })
    attnRequests.value = res.data?.items || []
  } finally {
    attnLoading.value = false
  }
}

async function onExport() {
  if (loading.value || error.value || !appliedParams.value) return
  exporting.value = true
  try {
    const blob = await fetchExport(appliedParams.value)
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
/* 区间预设：与下拉同高，读作一行筛选而不是独立控件 */
.preset :deep(.el-radio-button__inner) { padding: 9px 14px; font-size: 13.5px; }

/* 环比一行：只讲"比上期多/少"，不堆更多指标 */
.compare-note { margin: -8px 0 12px; font-size: 12.5px; color: var(--ink-500); }
.compare-note b { font-weight: 650; }
.compare-note b.is-up { color: var(--danger-600, #c2410c); }
.compare-note b.is-down { color: var(--success-700, #1b7f4d); }
.compare-note b.is-flat { color: var(--ink-700); }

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
.fact-hint { color: var(--ink-400); font-size: 12.5px; }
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
/* 只剩一张排名图时不要缩在半栏里 */
.chart-grid.is-single { grid-template-columns: minmax(0, 1fr); }

/* 关注名单 */
.attn-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 20px;
  border-bottom: 1px solid var(--line-light);
  background: var(--bg-subtle);
  font-size: 12.5px;
  color: var(--ink-500);
}
.attn-num b { color: var(--ink-900); font-weight: 700; font-size: 15px; margin-right: 2px; }
.attn-signals { display: flex; gap: 6px; flex-wrap: wrap; }
.attn-more {
  margin-top: 10px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--ink-500);
  font-size: 13px;
  line-height: 1.6;
}
.attn-chip {
  padding: 1px 9px;
  border-radius: 999px;
  background: var(--warning-soft);
  color: var(--warning);
  font-size: 12.5px;
  font-weight: 600;
}
.attn-none { font-size: 12.5px; color: var(--ink-400); }
.sig { margin-right: 4px; }
.cell-name { font-weight: 600; color: var(--ink-900); }
.cell-sub { margin-left: 6px; font-size: 12.5px; color: var(--ink-400); }
.go { color: var(--ink-300); }
:deep(.is-clickable) { cursor: pointer; }

.filters-toggle { display: none; }
.link { color: var(--brand-600); cursor: pointer; }
.crumb { margin-bottom: 12px; color: var(--ink-500); font-size: 13px; }
.crumb-link { cursor: pointer; color: var(--brand-600); background: none; border: none; padding: 0; font: inherit; }
.crumb-link:focus-visible { outline: 2px solid var(--brand-500); outline-offset: 2px; border-radius: 4px; }
.crumb-sep { margin: 0 6px; }
.detail-row { display: flex; justify-content: space-between; padding: 8px 0; font-size: 14px; }
.type-break { margin-top: 12px; }
.detail-tip { margin-top: 12px; color: var(--ink-500); font-size: 13px; }

/* 关注学生抽屉 */
.attn-drawer :deep(.el-drawer__body) { padding: 0; display: flex; flex-direction: column; }
.attn-head {
  display: flex; align-items: center; gap: 12px;
  padding: 16px 22px; border-bottom: 1px solid var(--line-light); flex: none;
}
.attn-avatar { background: var(--brand-gradient); color: #fff; font-weight: 600; font-size: 15px; flex: none; }
.attn-who { flex: 1; min-width: 0; }
.attn-name { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 650; color: var(--ink-900); }
.attn-meta { font-size: 12.5px; color: var(--ink-500); margin-top: 2px; }
.attn-close {
  width: 30px; height: 30px; border: 1px solid var(--line); border-radius: 8px;
  background: var(--surface); color: var(--ink-500); cursor: pointer; flex: none;
  display: flex; align-items: center; justify-content: center;
}
.attn-close:hover { background: var(--bg-hover); color: var(--ink-900); }
.attn-body { flex: 1; overflow-y: auto; padding: 16px 20px 26px; display: flex; flex-direction: column; gap: 18px; }

.attn-stats {
  display: grid; grid-template-columns: repeat(4, 1fr); gap: 1px;
  background: var(--line-light); border-radius: var(--radius-sm); overflow: hidden;
}
.attn-stat { background: var(--surface); padding: 12px 14px; display: flex; flex-direction: column; gap: 2px; }
.attn-stat b { font-size: 19px; font-weight: 650; color: var(--ink-900); font-variant-numeric: tabular-nums; }
.attn-stat span { font-size: 12.5px; color: var(--ink-500); }

.attn-block { border-top: 1px solid var(--line-light); padding-top: 14px; }
.attn-block__title {
  display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap;
  font-size: 14px; font-weight: 600; color: var(--ink-800); margin-bottom: 10px;
}
.attn-block__hint { font-size: 12.5px; font-weight: 400; color: var(--ink-400); }

.sig-list { margin: 0; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 8px; }
.sig-list li { display: flex; flex-direction: column; gap: 1px; padding: 8px 10px; background: var(--warning-soft); border-radius: 8px; }
.sig-name { font-size: 13px; font-weight: 650; color: var(--warning); }
.sig-reason { font-size: 12.5px; color: var(--ink-600); }

.base-grid { display: grid; gap: 8px; }
.base-grid > div + div { padding-top: 8px; border-top: 1px solid var(--line-light); }
.base-grid > div { display: flex; justify-content: space-between; gap: 8px; font-size: 13px; color: var(--ink-500); }
.base-grid b { color: var(--ink-800); font-weight: 650; font-variant-numeric: tabular-nums; }

@media (max-width: 1100px) {
  .chart-grid { grid-template-columns: 1fr; }
}
@media (max-width: 768px) {
  .stats-filters { display: none; }
  .stats-filters.open { display: flex; }
  .filters-toggle { display: inline-flex; }
  .stats-filters :deep(.el-date-editor),
  .stats-filters :deep(.el-select) { width: 100% !important; }
  .attn-stats { grid-template-columns: repeat(2, 1fr); }
}
</style>
