<template>
  <div class="analysis-page page-enter">
    <PageHeader title="请假分析" desc="看清谁经常请假；命中规则的会标出原因，只用于核实与关怀。" />

    <div class="filterbar filterbar--plain analysis-filters">
      <el-date-picker v-model="month" type="month" value-format="YYYY-MM" :clearable="false"
                      aria-label="统计月份" @change="load" />
      <el-select v-model="classId" placeholder="选择班级" aria-label="班级" :loading="classesLoading" @change="load">
        <el-option v-for="c in classes" :key="c.classId" :label="c.name" :value="c.classId" />
      </el-select>
      <el-select v-model="focus" placeholder="关注范围" aria-label="关注范围">
        <el-option label="全部学生" value="all" />
        <el-option label="只看有提示" value="flagged" />
      </el-select>
      <el-input v-model="keyword" placeholder="姓名 / 学号" aria-label="姓名或学号" clearable />
    </div>

    <section class="panel analysis-panel" :aria-busy="loading || classesLoading">
      <header class="panel__head">
        <div>
          <h2 class="panel__title">{{ currentClass?.name || '班级' }} · 请假情况</h2>
          <p class="panel__desc">{{ month }} · 按请假开始日期归月，只统计已批准的请假；待审批不计入。</p>
        </div>
      </header>

      <div v-if="!error && !loading && roster.length" class="overview">
        <span><b>{{ roster.length }}</b> 人在册</span>
        <span><b>{{ leavers }}</b> 人有已批准请假</span>
        <span><b>{{ flagged }}</b> 人触发关注提示</span>
      </div>
      <!-- 没命中规则时明确说清楚"这是检查过后的结果"，而不是留一列"无提示"让人以为是没做 -->
      <p v-if="!error && !loading && leavers && !flagged && !keyword && focus === 'all'" class="overview-note">
        本月没有学生触发关注规则。点开任意学生可看他的请假记录、同班均值和全班位置。
      </p>

      <div v-if="loading || classesLoading" class="analysis-state" role="status">正在加载班级数据…</div>
      <EmptyState v-else-if="error" title="请假分析加载失败">
        <el-button @click="classes.length ? load() : init()">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!classes.length" title="暂无可查看的班级" />
      <!-- 整月零请假时列 12 行 0 次没有信息量，直接说明"这个月没人请假" -->
      <EmptyState v-else-if="!leavers" title="本月没有已批准的请假"
                  desc="待审批的申请不计入统计；可切换月份查看其它月份。" />
      <EmptyState v-else-if="!visibleRows.length"
                  :title="keyword ? '没有匹配的学生' : focus === 'flagged' ? '本月没有命中关注规则的学生' : '本班暂无在册学生'" />
      <div v-else class="analysis-table-wrap">
        <table class="analysis-table" aria-label="班级请假情况">
          <thead><tr><th scope="col">学生</th><th scope="col">请假次数</th><th scope="col">累计天数</th><th scope="col">关注提示</th><th scope="col"><span class="visually-hidden">操作</span></th></tr></thead>
          <tbody>
            <tr v-for="row in visibleRows" :key="row.studentId">
              <td><strong>{{ row.name }}</strong><span class="student-no">{{ row.studentNo }}</span></td>
              <td><span class="mobile-label">请假次数</span>{{ row.times }} 次</td>
              <td><span class="mobile-label">累计天数</span>{{ n(row.days) }} 天</td>
              <td class="signal-cell">
                <template v-if="row.signals?.length">
                  <el-tag size="small" :type="row.attention === 'HIGH' ? 'danger' : 'warning'">{{ levelLabel(row.attention) }}</el-tag>
                  <span class="signal-note">{{ row.signals.map(s => s.label).join('、') }}</span>
                </template>
                <span v-else class="signal-note is-quiet">无提示</span>
              </td>
              <td><el-button type="primary" link :aria-label="`查看${row.name}的请假分析`" @click="open(row)">查看分析</el-button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <el-drawer v-model="drawer" title="学生请假分析" size="min(100%, 660px)" append-to-body @close="++detailSeq">
      <div v-if="selected" class="detail-body">
        <div class="detail-head">
          <h2>{{ selected.name }}</h2>
          <span>{{ selected.studentNo }} · {{ selected.className || currentClass?.name }} · {{ analysisMonth }}</span>
        </div>

        <section class="detail-section" aria-label="关注依据">
          <h3>{{ selected.signals?.length ? levelLabel(selected.attention) : analysisMonth + ' 未触发关注规则' }}</h3>
          <ul v-if="selected.signals?.length" class="signal-list">
            <li v-for="s in selected.signals" :key="s.code"><strong>{{ s.label }}</strong><span>{{ s.reason }}</span></li>
          </ul>
          <p class="muted">提示只用于人工核实或关怀，不代表违规，也不会影响审批结果。</p>
        </section>

        <section class="detail-section" aria-label="与同班同学比较">
          <h3>和同班同学比</h3>
          <p v-if="detailLoading" class="muted" role="status">正在加载同班数据与上月记录…</p>
          <template v-else-if="baseline">
            <div class="table-scroll">
              <table class="comparison-table" aria-label="本月指标、同班均值与全班位置">
                <thead><tr>
                  <th scope="col">指标</th>
                  <th scope="col">{{ analysisMonth }}</th>
                  <th scope="col">同班均值</th>
                  <th scope="col">全班位置</th>
                </tr></thead>
                <tbody><tr v-for="m in metricRows" :key="m.key">
                  <th scope="row">{{ m.label }}</th>
                  <td><strong>{{ n(selected[m.key]) }}{{ m.unit }}</strong></td>
                  <td>{{ avgText(m) }}</td>
                  <td>{{ rankText(m) }}</td>
                </tr></tbody>
              </table>
            </div>
            <p class="muted">{{ peerNote }}</p>
            <p class="muted">{{ previousNote }}</p>
          </template>
          <p v-else class="muted">同班比较加载失败。<el-button type="primary" link @click="loadDetail">重试</el-button></p>
        </section>

        <section class="detail-section" aria-label="请假记录">
          <h3>{{ analysisMonth }} 请假记录</h3>
          <p class="muted">待审批、驳回等记录可用于核对，不计入上方统计。</p>
          <ul v-if="records?.length" class="record-list">
            <li v-for="record in records" :key="record.requestId">
              <span><strong>{{ record.typeName }}</strong> · {{ formatLeaveRange(record) }}</span>
              <StatusTag :status="record.status" size="small" />
            </li>
          </ul>
          <p v-else-if="records" class="muted">该生本月没有请假记录。</p>
          <p v-else-if="!detailLoading" class="muted">记录加载失败。<el-button type="primary" link @click="loadDetail">重试</el-button></p>
        </section>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { scopeClasses, scopeMonth, scopeMonthStudent } from '../api/scope'
import { nowInput } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import EmptyState from '../components/EmptyState.vue'
import PageHeader from '../components/PageHeader.vue'
import StatusTag from '../components/StatusTag.vue'

const currentMonth = nowInput().slice(0, 7)
const month = ref(currentMonth)
const classId = ref(null)
const classes = ref([])
const roster = ref([])
const keyword = ref('')
const focus = ref('all')
const loading = ref(false)
const classesLoading = ref(false)
const error = ref(false)
let listSeq = 0
let detailSeq = 0

const drawer = ref(false)
const selected = ref(null)
const analysisMonth = ref('')
const baseline = ref(null)
const records = ref(null)
const previous = ref(null)
const detailLoading = ref(false)

const metricRows = [
  { key: 'times', label: '请假次数', unit: ' 次', avgKey: 'avgTimes', rankKey: 'rankTimes' },
  { key: 'days', label: '累计天数', unit: ' 天', avgKey: 'avgDays', rankKey: 'rankDays' },
  { key: 'periods', label: '涉及节数', unit: ' 节', avgKey: 'avgPeriods', rankKey: 'rankPeriods' }
]
const levelLabel = value => value === 'HIGH' ? '建议核实' : '需要留意'
const priority = { HIGH: 2, WATCH: 1 }
const n = value => Number(Number(value || 0).toFixed(2))
const priorMonth = value => {
  const [year, m] = value.split('-').map(Number)
  return m === 1 ? `${year - 1}-12` : `${year}-${String(m - 1).padStart(2, '0')}`
}
const currentClass = computed(() => classes.value.find(c => c.classId === classId.value))
const leavers = computed(() => roster.value.filter(row => row.times > 0).length)
const flagged = computed(() => roster.value.filter(row => row.signals?.length).length)
const visibleRows = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return roster.value.filter(row => (focus.value === 'all' || row.signals?.length) &&
    (!kw || [row.name, row.studentNo].some(value => String(value ?? '').toLowerCase().includes(kw))))
    .sort((a, b) => (priority[b.attention] || 0) - (priority[a.attention] || 0) ||
      b.times - a.times || b.days - a.days || String(a.studentNo).localeCompare(String(b.studentNo)))
})

/** 同班均值的分母口径必须说清楚，否则"均值 2 天"会被当成 12 个人的平均。 */
const peerNote = computed(() => {
  const peers = baseline.value?.peerCount ?? 0
  return peers
    ? `同班均值来自本月有已批准请假的 ${peers} 名同学（不含该生）；全班位置按 ${baseline.value?.classStudents ?? 0} 名在册学生计算。`
    : `本月其他同学都没有已批准请假，同班均值无法计算；全班位置按 ${baseline.value?.classStudents ?? 0} 名在册学生计算。`
})

const previousNote = computed(() => {
  if (!previous.value) return ''
  const label = priorMonth(analysisMonth.value)
  return previous.value.times > 0
    ? `上月（${label}）请假 ${previous.value.times} 次、${n(previous.value.days)} 天。`
    : `上月（${label}）没有已批准的请假。`
})

function avgText(m) {
  // peerCount 为 0 时后端并不知道"同班平均"，此时必须显示"—"，不能把 0 当成"大家都没请假"
  if (!baseline.value?.peerCount) return '—'
  const value = baseline.value?.[m.avgKey]
  if (value == null) return '—'
  return `${n(value)}${m.unit}`
}

/** 全班位置用并列名次表达：同分同一位，并给出分母，避免"第 1"和"并列第 1"混淆。 */
function rankText(m) {
  const pos = baseline.value?.[m.rankKey]
  if (!pos) return '—'
  const prefix = pos.tied > 1 ? '并列' : ''
  return `${prefix}第 ${pos.rank} / ${pos.total} 人`
}

async function init() {
  classesLoading.value = true
  error.value = false
  try {
    classes.value = (await scopeClasses()).data?.items || []
    classId.value = classes.value[0]?.classId ?? null
    await load()
  } catch {
    error.value = true
  } finally {
    classesLoading.value = false
  }
}

async function load() {
  if (!classId.value) return
  const seq = ++listSeq
  roster.value = []
  loading.value = true
  error.value = false
  try {
    const res = await scopeMonth({ classId: classId.value, month: month.value })
    if (seq === listSeq) roster.value = res.data?.rows || []
  } catch {
    if (seq === listSeq) error.value = true
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function open(row) {
  selected.value = row
  analysisMonth.value = month.value
  baseline.value = null
  records.value = null
  previous.value = null
  drawer.value = true
  void loadDetail()
}

async function loadDetail() {
  if (!selected.value) return
  const seq = ++detailSeq
  const id = selected.value.studentId
  const current = analysisMonth.value
  detailLoading.value = true
  baseline.value = null
  previous.value = null
  records.value = null
  const [thisMonth, lastMonth] = await Promise.allSettled([
    scopeMonthStudent(id, { month: current, classId: selected.value.classId }),
    scopeMonthStudent(id, { month: priorMonth(current), classId: selected.value.classId })
  ])
  if (seq !== detailSeq) return
  const data = thisMonth.status === 'fulfilled' ? thisMonth.value?.data : null
  baseline.value = data?.baseline ?? null
  records.value = data?.items ?? null
  previous.value = lastMonth.status === 'fulfilled' ? (lastMonth.value?.data?.summary ?? null) : null
  detailLoading.value = false
}

onMounted(init)
</script>

<style scoped>
.analysis-page { display: flex; flex-direction: column; gap: 12px; }
.analysis-page :deep(.page-header) { margin-bottom: 0; }
.analysis-filters { padding: 0; flex-wrap: wrap; }
.analysis-filters > * { width: min(188px, 100%); }
.analysis-panel h2, .analysis-panel p { margin: 0; }
.overview { display: flex; flex-wrap: wrap; gap: 8px 26px; padding: 11px 20px; background: var(--bg-subtle); color: var(--ink-600); }
.overview b { color: var(--ink-900); font-variant-numeric: tabular-nums; }
.overview-note { padding: 10px 20px; border-bottom: 1px solid var(--line-light); color: var(--ink-600); font-size: 13.5px; }
.analysis-state { padding: 20px; color: var(--ink-600); }
.analysis-table, .comparison-table { width: 100%; border-collapse: collapse; text-align: left; font-variant-numeric: tabular-nums; }
.analysis-table th, .analysis-table td { padding: 11px 16px; border-bottom: 1px solid var(--line-light); }
.analysis-table th { color: var(--ink-600); font-size: 13px; }
.analysis-table td { font-size: 14px; }
.analysis-table tr:last-child td { border-bottom: 0; }
.analysis-table td:last-child { text-align: right; }
.student-no, .signal-note { color: var(--ink-600); font-size: 13px; }
.student-no { display: block; margin-top: 2px; }
.signal-note.is-quiet { color: var(--ink-400); }
.signal-cell .el-tag + .signal-note { margin-left: 8px; }
.mobile-label { display: none; }
.visually-hidden { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
.detail-body { color: var(--ink-900); }
.detail-head h2 { margin: 0 0 4px; font-size: 23px; }
.detail-head span, .muted { color: var(--ink-600); font-size: 13.5px; }
.detail-section { padding: 16px 0; margin-top: 10px; border-top: 1px solid var(--line-light); }
.detail-section h3 { margin: 0 0 8px; font-size: 16px; }
.detail-section p { margin: 7px 0; }
.signal-list, .record-list { list-style: none; margin: 0; padding: 0; }
.signal-list li, .record-list li { display: flex; align-items: baseline; gap: 5px 12px; flex-wrap: wrap; padding: 8px 0; }
.signal-list li + li, .record-list li + li { border-top: 1px solid var(--line-light); }
.signal-list span { color: var(--ink-700); font-size: 14px; }
.table-scroll { overflow-x: auto; }
.comparison-table { margin: 10px 0 4px; min-width: 380px; }
.comparison-table th, .comparison-table td { padding: 8px 6px; border-bottom: 1px solid var(--line-light); font-size: 14px; }
.comparison-table thead { background: var(--bg-subtle); }
.comparison-table td { white-space: nowrap; }
@media (max-width: 660px) {
  .analysis-table thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  .analysis-table, .analysis-table tbody { display: block; }
  .analysis-table tr { display: grid; grid-template-columns: 1fr 1fr; padding: 10px 14px; border-bottom: 1px solid var(--line-light); }
  .analysis-table td { padding: 4px 0; border: 0; }
  .analysis-table td:first-child { grid-column: 1 / -1; }
  .mobile-label { display: inline; color: var(--ink-600); margin-right: 4px; }
  .signal-cell .el-tag + .signal-note { display: block; margin: 4px 0 0; }
  .analysis-filters > * { width: calc(50% - 6px); }
  .comparison-table th, .comparison-table td { padding: 7px 4px; font-size: 13px; }
}
</style>
