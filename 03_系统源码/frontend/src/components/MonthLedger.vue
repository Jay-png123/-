<template>
  <div class="ledger">
    <!-- 工具条：月份 + 搜索 + 导出。月份是台账的主维度，放在最左，不再塞进侧栏标题里 -->
    <div class="filterbar filterbar--plain ledger-bar">
      <el-date-picker v-model="month" type="month" value-format="YYYY-MM" :clearable="false"
                      placeholder="选择月份" style="width:140px" @change="reload" />
      <el-input v-if="level === 'STUDENT'" v-model="keyword" placeholder="姓名 / 学号" clearable
                style="width:180px" @change="load">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <!--
        快捷查人：考勤最常问的是"某个学生这个月怎么样"，不该逼老师先点进学院→专业→班级。
        这里按姓名/学号直接搜到人，选中即打开该生的月度明细抽屉。
      -->
      <el-autocomplete v-if="canDrill" v-model="personQuery" :fetch-suggestions="searchPerson"
                       placeholder="直接查学生：姓名 / 学号" clearable style="width:220px"
                       value-key="value" popper-class="person-popper" @select="onPickPerson">
        <template #prefix><el-icon><Search /></el-icon></template>
        <template #default="{ item }">
          <div class="person-hit">
            <span class="person-hit__name">{{ item.row.name }}</span>
            <span class="person-hit__meta">{{ item.row.studentNo }} · {{ item.row.className || '—' }}</span>
          </div>
        </template>
      </el-autocomplete>
      <span class="filterbar__spacer" />
      <template v-if="canAnalyze">
        <el-tooltip content="有效请假按开始日期归属月份；待审单独计数。导出包含本层全部记录，不受姓名搜索影响。" placement="top">
          <span class="ledger-bar__note" tabindex="0">统计口径</span>
        </el-tooltip>
        <el-button :loading="exporting" :disabled="loading || loadError" @click="onExport">导出本层全部</el-button>
      </template>
    </div>

    <!-- 面包屑：四级下钻的当前位置，替代原来的左侧树 -->
    <nav class="crumb" aria-label="台账层级">
      <button type="button" class="crumb__link" :class="{ 'is-current': !collegeId }"
              @click="jumpTo('ROOT')">全部可见范围</button>
      <template v-if="collegeId">
        <span class="crumb__sep">/</span>
        <button type="button" class="crumb__link" :class="{ 'is-current': !majorId }"
                @click="jumpTo('COLLEGE')">{{ scope.collegeName || '学院' }}</button>
      </template>
      <template v-if="majorId">
        <span class="crumb__sep">/</span>
        <button type="button" class="crumb__link" :class="{ 'is-current': !classId }"
                @click="jumpTo('MAJOR')">{{ scope.majorName || '专业' }}</button>
      </template>
      <template v-if="classId">
        <span class="crumb__sep">/</span>
        <span class="crumb__current">{{ scope.className || '班级' }}</span>
      </template>
    </nav>

    <MetricStrip :items="kpis" :columns="4" />

    <div class="facts">
      <span class="fact"><b>{{ summary.leavers ?? 0 }}</b> 人本月请过假</span>
      <span class="fact-sep" />
      <span class="fact"><b>{{ summary.onLeave ?? 0 }}</b> 人当前在假</span>
      <span class="fact-sep" />
      <span class="fact"><b>{{ summary.pending ?? 0 }}</b> 件待审</span>
      <span class="fact-sep" />
      <span class="fact">单次最长 <b>{{ fmtDay(maxDays) }}</b> 天</span>
      <template v-if="canAnalyze">
        <span class="fact-sep" />
        <span class="fact">人均 <b>{{ fmtDay(summary.avgDays) }}</b> 天</span>
      </template>
    </div>

    <section class="panel">
      <header class="panel__head">
        <div>
          <div class="panel__title">{{ panelTitle }}</div>
          <div class="panel__desc">{{ panelDesc }}</div>
        </div>
        <div class="panel__actions">
          <el-button link type="primary" :loading="loading" @click="load">刷新</el-button>
        </div>
      </header>

      <!-- 汇总层级：学院 / 专业 / 班级 -->
      <div class="compact-records" v-loading="loading">
        <article v-for="row in rows" :key="row.id ?? row.studentId ?? row.name" class="compact-record">
          <div class="compact-record__line">
            <b>{{ row.name }}</b>
            <el-button v-if="level === 'STUDENT' || canDrill" type="primary" plain @click="level === 'STUDENT' ? openStudent(row) : drill(row)">{{ level === 'STUDENT' ? '明细' : '查看' }}</el-button>
          </div>
          <p v-if="row.studentNo">{{ row.studentNo }}</p>
          <p>{{ row.times ?? 0 }} 人次 · {{ fmtDay(row.days) }} 天<span v-if="row.pending"> · 待审 {{ row.pending }}</span></p>
        </article>
        <EmptyState v-if="!loading && !rows.length" :title="loadError ? '台账加载失败' : keyword ? '没有符合条件的学生' : `当前范围内没有${dimLabel}`">
          <el-button v-if="loadError" @click="load">重试</el-button>
        </EmptyState>
      </div>
      <el-table v-if="level !== 'STUDENT'" class="wide-records" :data="rows" v-loading="loading" @row-click="drill"
                :row-class-name="() => (canDrill ? 'is-clickable' : '')">
        <template #empty>
          <EmptyState v-if="!loading" icon="Files" :title="loadError ? '台账加载失败' : `当前范围内没有${dimLabel}`">
            <el-button v-if="loadError" @click="load">重试</el-button>
          </EmptyState>
        </template>
        <el-table-column :label="dimLabel" min-width="210">
          <template #default="{ row }">
            <span class="cell-name">{{ row.name }}</span>
            <span v-if="row.grade" class="cell-sub">{{ row.grade }} 级</span>
          </template>
        </el-table-column>
        <el-table-column prop="classCount" label="班级数" width="88" align="right" />
        <el-table-column prop="studentCount" label="在册" width="88" align="right" />
        <el-table-column prop="times" label="请假人次" width="100" align="right" sortable />
        <el-table-column prop="days" label="请假天数" width="100" align="right" sortable>
          <template #default="{ row }">{{ fmtDay(row.days) }}</template>
        </el-table-column>
        <el-table-column v-if="canAnalyze" prop="leaveRate" label="请假率" width="96" align="right" sortable>
          <template #default="{ row }">
            <span class="rate" :class="rateClass(row.leaveRate)">{{ pct(row.leaveRate) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="canAnalyze" prop="avgDays" label="人均天数" width="100" align="right" sortable>
          <template #default="{ row }">{{ fmtDay(row.avgDays) }}</template>
        </el-table-column>
        <el-table-column label="当前在假" width="96" align="right">
          <template #default="{ row }">
            <span :class="{ 'is-warn': row.onLeave > 0 }">{{ row.onLeave || 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="待审" width="80" align="right">
          <template #default="{ row }">
            <span :class="{ 'is-brand': row.pending > 0 }">{{ row.pending || 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="canDrill" width="60" align="right">
          <template #default><el-icon class="go"><ArrowRight /></el-icon></template>
        </el-table-column>
      </el-table>

      <!-- 学生层级：本月次数/天数 + 关注信号 + 当前状态 -->
      <el-table v-else class="wide-records" :data="rows" v-loading="loading" @row-click="openStudent"
                row-class-name="is-clickable">
        <template #empty>
          <EmptyState v-if="!loading" icon="User" :title="loadError ? '台账加载失败' : keyword ? '没有符合条件的学生' : '本班没有学生'">
            <el-button v-if="loadError" @click="load">重试</el-button>
          </EmptyState>
        </template>
        <el-table-column label="学生" min-width="150">
          <template #default="{ row }">
            <span class="cell-name">{{ row.name }}</span>
            <span class="cell-sub">{{ row.studentNo }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="times" label="本月次数" width="96" align="right" sortable />
        <el-table-column prop="days" label="本月天数" width="96" align="right" sortable>
          <template #default="{ row }">{{ fmtDay(row.days) }}</template>
        </el-table-column>
        <el-table-column prop="periods" label="本月节数" width="96" align="right" sortable />
        <el-table-column prop="maxDays" label="单次最长" width="96" align="right" sortable>
          <template #default="{ row }">{{ row.maxDays ? fmtDay(row.maxDays) : '—' }}</template>
        </el-table-column>
        <el-table-column label="最近一次" min-width="150">
          <template #default="{ row }">
            <template v-if="row.lastStart">
              <span>{{ String(row.lastStart).slice(0, 10) }}</span>
              <span class="cell-sub">{{ row.lastType }}</span>
            </template>
            <span v-else class="cell-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="96">
          <template #default="{ row }">
            <el-tag size="small" :type="stateType(row.state)">{{ stateLabel(row.state) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canAnalyze" label="关注" min-width="180">
          <template #default="{ row }">
            <template v-if="row.signals?.length">
              <el-tooltip v-for="s in row.signals" :key="s.code" :content="s.reason" placement="top">
                <el-tag size="small" class="sig" :type="row.attention === 'HIGH' ? 'danger' : 'warning'">
                  {{ s.label }}
                </el-tag>
              </el-tooltip>
            </template>
            <span v-else class="cell-muted">—</span>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <!-- 个人视角：本月明细 + 与同班的相对位置（老师看，不是学生自查） -->
    <el-drawer v-model="drawer" size="620px" :with-header="false" class="stu-drawer">
      <template v-if="detail">
        <header class="stu-head">
          <el-avatar :size="40" class="stu-avatar">{{ (detail.student.name || '?').slice(0, 1) }}</el-avatar>
          <div class="stu-who">
            <div class="stu-name">
              {{ detail.student.name }}
              <template v-if="canAnalyze">
                <el-tag v-if="detail.attention === 'HIGH'" size="small" type="danger">建议核实</el-tag>
                <el-tag v-else-if="detail.attention === 'WATCH'" size="small" type="warning">需要留意</el-tag>
              </template>
            </div>
            <div class="stu-meta">{{ detail.student.studentNo }} · {{ detail.student.className }}</div>
          </div>
          <button class="stu-close" type="button" aria-label="关闭" @click="drawer = false">
            <el-icon><Close /></el-icon>
          </button>
        </header>

        <div class="stu-body" v-loading="detailLoading">
          <div class="stu-stats">
            <div class="stu-stat"><b>{{ detail.summary.times }}</b><span>本月次数</span></div>
            <div class="stu-stat"><b>{{ fmtDay(detail.summary.days) }}</b><span>本月天数</span></div>
            <div class="stu-stat"><b>{{ detail.summary.periods }}</b><span>本月节数</span></div>
            <div class="stu-stat"><b>{{ fmtDay(detail.summary.maxDays) }}</b><span>单次最长</span></div>
          </div>

          <p v-if="!canAnalyze" class="stu-scope-note">
            本岗位职责为考勤核实，这里只提供本月请假状态与时间；同班比较、关注提示与批量导出需另行授权。
          </p>

          <!-- 班内位置：老师判断"是不是明显偏多"的参照系，给出名次而不是抽象的百分位 -->
          <section v-if="canAnalyze && detail.baseline" class="stu-block">
            <div class="stu-block__title">
              与同班比较
              <span class="stu-block__hint">
                参照同班 {{ detail.baseline.peerCount }} 名本月请过假的同学，共 {{ detail.baseline.classStudents }} 人在册
              </span>
            </div>
            <div v-for="m in compareRows" :key="m.label" class="cmp-row">
              <span class="cmp-label">{{ m.label }}</span>
              <div class="cmp-bars">
                <div class="cmp-bar">
                  <i class="is-me" :style="{ width: m.mePct + '%' }" />
                  <b>本人 {{ m.me }}</b>
                </div>
                <div class="cmp-bar">
                  <i :style="{ width: m.avgPct + '%' }" />
                  <b>班均 {{ m.avg }}</b>
                </div>
              </div>
              <span class="cmp-rank">{{ m.rank }}</span>
            </div>
          </section>

          <section v-if="canAnalyze && detail.signals?.length" class="stu-block">
            <div class="stu-block__title">关注信号<span class="stu-block__hint">命中行为模式类信号才会判为建议核实</span></div>
            <ul class="sig-list">
              <li v-for="s in detail.signals" :key="s.code">
                <span class="sig-name">{{ s.label }}</span>
                <span class="sig-reason">{{ s.reason }}</span>
              </li>
            </ul>
          </section>

          <section class="stu-block">
            <div class="stu-block__title">本月请假记录<span class="stu-block__hint">含待审与已驳回，核查要看全过程</span></div>
            <el-table :data="detail.items" size="small">
              <template #empty><EmptyState icon="Document" title="本月没有请假记录" /></template>
              <el-table-column prop="typeName" label="假别" width="72" />
              <el-table-column label="时段" min-width="150">
                <template #default="{ row }">
                  <div class="slot-range">
                    <span>{{ rangeParts(row)[0] }}</span>
                    <span v-if="rangeParts(row)[1]" class="slot-range__to">→ {{ rangeParts(row)[1] }}</span>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="天数" width="60" align="right">
                <template #default="{ row }">{{ fmtDay(row.days) }}</template>
              </el-table-column>
              <el-table-column label="状态" width="88">
                <template #default="{ row }"><StatusTag :status="row.status" size="small" /></template>
              </el-table-column>
              <el-table-column prop="requestNo" label="单号" min-width="150" show-overflow-tooltip />
            </el-table>
          </section>
        </div>
      </template>
      <div v-else class="stu-loading" v-loading="true" />
    </el-drawer>
  </div>
</template>

<script setup>
/**
 * 月度请假台账：学院 → 专业 → 班级 → 学生四级下钻。
 *
 * <p>为什么不是"左树 + 右表"：组织规模到 5 学院 × 12 专业 × 若干班时，左树会退化成
 * 上百行滚动列表，而台账本质是"同一张表按层级过滤"，面包屑 + 行点击下钻更省空间、
 * 也更容易解释"我导出的到底是哪一层"。
 *
 * <p>为什么是"月"而不是"日"：考勤岗的职责是月度核查与上报，单日快照只能回答
 * "今天谁不在"，回答不了"这个月这个班请了多少、谁请得多"。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { scopeMonth, scopeMonthStudent, scopeStudents, fetchMonthExport } from '../api/scope'
import { saveBlob } from '../utils/download'
import { formatLeaveRange } from '../utils/periodSlots'
import MetricStrip from './MetricStrip.vue'
import EmptyState from './EmptyState.vue'
import StatusTag from './StatusTag.vue'

const month = ref(new Date().toISOString().slice(0, 7))
const collegeId = ref(null)
const majorId = ref(null)
const classId = ref(null)
const keyword = ref('')
const personQuery = ref('')

const loading = ref(false)
const exporting = ref(false)
const loadError = ref(false)
let loadSeq = 0
const data = ref({ level: 'COLLEGE', rows: [], summary: {}, scope: {}, canDrillStudent: false })

const drawer = ref(false)
const detail = ref(null)
const detailLoading = ref(false)

const level = computed(() => data.value.level || 'COLLEGE')
const rows = computed(() => data.value.rows || [])
const summary = computed(() => data.value.summary || {})
const scope = computed(() => data.value.scope || {})
const canDrill = computed(() => data.value.canDrillStudent === true && level.value !== 'STUDENT')

const dimLabel = computed(() => ({
  COLLEGE: '学院', MAJOR: '专业', CLASS: '班级', STUDENT: '学生'
}[level.value] || '范围'))

const maxDays = computed(() => rows.value.reduce((m, r) => Math.max(m, Number(r.maxDays || 0)), 0))

const panelTitle = computed(() => {
  if (level.value === 'STUDENT') return `${scope.value.className || '本班'} · 学生明细`
  return `各${dimLabel.value}本月请假情况`
})

const panelDesc = computed(() => {
  const base = `${month.value} · 共 ${rows.value.length} 个${dimLabel.value}`
  return canDrill.value ? `${base} · 点行继续下钻` : base
})

const kpis = computed(() => {
  const items = [
    { key: 'students', label: '在册学生', value: summary.value.studentCount ?? 0, unit: '人', tone: 'brand', hint: '当前范围内' },
    { key: 'times', label: '请假人次', value: summary.value.times ?? 0, unit: '人次', tone: 'brand', hint: '有效请假' },
    { key: 'days', label: '请假天数', value: fmtDay(summary.value.days), unit: '天', tone: 'violet', hint: '半天按 0.5 计' }
  ]
  // 请假率是比率型研判指标，考勤岗只保留计数与时间
  if (canAnalyze.value) {
    items.push({ key: 'rate', label: '请假率', value: pct(summary.value.leaveRate), tone: 'warning', hint: '人次 ÷ 在册学生' })
  }
  return items
})

/** 后端按月台下发的 analysisVisible 决定是否给分析口径（同班均值/名次/关注信号）与导出。 */
const canAnalyze = computed(() => data.value.analysisVisible !== false)

/** 班内位置：条宽按"本人 vs 班均"的相对比例，名次比百分位更好懂。 */
const compareRows = computed(() => {
  const d = detail.value
  if (!d) return []
  const b = d.baseline || {}
  const s = d.summary || {}
  const items = [
    { label: '请假次数', me: s.times ?? 0, avg: b.avgTimes ?? 0, rank: b.rankTimes },
    { label: '请假天数', me: s.days ?? 0, avg: b.avgDays ?? 0, rank: b.rankDays }
  ]
  return items.map((x) => {
    const max = Math.max(Number(x.me), Number(x.avg), 1)
    return {
      ...x,
      me: fmtDay(x.me),
      avg: fmtDay(x.avg),
      mePct: Math.max(3, Math.round((Number(x.me) / max) * 100)),
      avgPct: Math.max(3, Math.round((Number(x.avg) / max) * 100)),
      rank: rankText(x.rank)
    }
  })
})

/**
 * 名次文案：后端返回 {rank, tied, total} 对象，而不是单个数字。
 * 并列时写“并列第 N 名”，并带上总人数，避免“第 [object Object] 名”。
 */
function rankText(pos) {
  if (!pos) return '—'
  if (typeof pos === 'number') return `第 ${pos} 名`
  const rank = Number(pos.rank)
  if (!rank || Number.isNaN(rank)) return '—'
  const tied = Number(pos.tied) > 1
  const total = Number(pos.total)
  return `${tied ? '并列' : ''}第 ${rank} 名${total ? ` / 共 ${total} 人` : ''}`
}

function fmtDay(v) {
  if (v == null || v === '') return '—'
  const n = Number(v)
  if (Number.isNaN(n)) return '—'
  return Number.isInteger(n) ? String(n) : String(Number(n.toFixed(1)))
}

/** 时段拆成"起 / 止"两行：560px 抽屉里一行放不下两个完整时间，硬换行会把日期从中间截断。 */
function rangeParts(row) {
  const text = formatLeaveRange(row) || '—'
  const idx = text.indexOf(' ~ ')
  if (idx < 0) return [text, '']
  return [text.slice(0, idx), text.slice(idx + 3)]
}

function pct(v) {
  return v == null ? '—' : (Number(v) * 100).toFixed(1) + '%'
}

function rateClass(v) {
  const n = Number(v || 0)
  if (n >= 1) return 'is-danger'
  if (n >= 0.5) return 'is-warn'
  return ''
}

function stateLabel(s) {
  return { ON_LEAVE: '在假', PENDING: '待审', HAS_LEAVE: '在校', NONE: '在校' }[s] || '在校'
}
function stateType(s) {
  return { ON_LEAVE: 'warning', PENDING: 'danger' }[s] || 'success'
}

async function load() {
  const seq = ++loadSeq
  loading.value = true
  loadError.value = false
  try {
    const res = await scopeMonth({
      month: month.value,
      collegeId: collegeId.value || undefined,
      majorId: majorId.value || undefined,
      classId: classId.value || undefined,
      keyword: classId.value ? keyword.value.trim() || undefined : undefined
    })
    if (seq === loadSeq) data.value = res.data || { level: 'COLLEGE', rows: [], summary: {}, scope: {} }
  } catch {
    if (seq === loadSeq) {
      loadError.value = true
      data.value = { ...data.value, rows: [], summary: {} }
    }
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function reload() {
  // 换月份后保持在当前层级，不把用户踢回顶层
  load()
}

function drill(row) {
  if (!canDrill.value) return
  if (level.value === 'COLLEGE') {
    collegeId.value = row.collegeId
    majorId.value = null
    classId.value = null
  } else if (level.value === 'MAJOR') {
    majorId.value = row.majorId
    classId.value = null
  } else if (level.value === 'CLASS') {
    classId.value = row.classId
    keyword.value = ''
  }
  load()
}

function jumpTo(target) {
  keyword.value = ''
  if (target === 'ROOT') {
    collegeId.value = null
    majorId.value = null
    classId.value = null
  } else if (target === 'COLLEGE') {
    majorId.value = null
    classId.value = null
  } else if (target === 'MAJOR') {
    classId.value = null
  }
  load()
}

/** 快捷查人：接职责名册接口按姓名/学号检索，取前 8 条做候选（选中后直接看月度明细）。 */
async function searchPerson(query, cb) {
  const q = (query || '').trim()
  if (q.length < 2) {
    cb([])
    return
  }
  try {
    const res = await scopeStudents({ keyword: q, date: new Date().toISOString().slice(0, 10) })
    const rows = res.data?.students || []
    cb(rows.slice(0, 8).map((r) => ({
      value: `${r.name}（${r.studentNo || ''}）`,
      studentId: r.studentId,
      row: r
    })))
  } catch (e) {
    cb([])
  }
}

function onPickPerson(item) {
  if (!item?.studentId) return
  personQuery.value = ''
  openStudent({ studentId: item.studentId })
}

async function openStudent(row) {
  drawer.value = true
  detail.value = null
  detailLoading.value = true
  try {
    const res = await scopeMonthStudent(row.studentId, { month: month.value })
    detail.value = res.data || null
  } catch (e) {
    ElMessage.error('个人月度明细加载失败')
    drawer.value = false
  } finally {
    detailLoading.value = false
  }
}

async function onExport() {
  exporting.value = true
  try {
    const blob = await fetchMonthExport({
      month: month.value,
      collegeId: collegeId.value || undefined,
      majorId: majorId.value || undefined,
      classId: classId.value || undefined
    })
    saveBlob(blob, `月度考勤台账_${month.value}.csv`)
    ElMessage.success('导出已开始')
  } catch (e) {
    ElMessage.error('导出失败')
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.ledger { display: flex; flex-direction: column; gap: 14px; min-width: 0; }

.ledger-bar { padding: 0; gap: 10px; }
.ledger-bar__note { font-size: 12.5px; color: var(--ink-400); }

/* 快捷查人下拉：一行里给姓名 + 学号/班级，避免同名认错人 */
.person-hit { display: flex; flex-direction: column; line-height: 1.35; }
.person-hit__name { font-size: 13.5px; color: var(--ink-800); }
.person-hit__meta { font-size: 12px; color: var(--ink-400); }

/* 面包屑：位置感比"左侧树"更强，也不占宽度 */
.crumb { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: 13.5px; }
.crumb__link {
  border: 0;
  background: none;
  padding: 2px 4px;
  border-radius: 6px;
  font: inherit;
  color: var(--brand-600);
  cursor: pointer;
}
.crumb__link:hover { background: var(--brand-50); }
.crumb__link.is-current { color: var(--ink-800); font-weight: 600; cursor: default; }
.crumb__link.is-current:hover { background: none; }
.crumb__sep { color: var(--ink-300); }
.crumb__current { color: var(--ink-900); font-weight: 650; padding: 2px 4px; }

.facts {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--ink-500);
  margin-top: -4px;
}
.fact b { color: var(--ink-800); font-weight: 650; font-variant-numeric: tabular-nums; }
.fact-sep { width: 1px; height: 11px; background: var(--line); }

.cell-name { font-weight: 600; color: var(--ink-900); }
.cell-sub { margin-left: 6px; font-size: 12.5px; color: var(--ink-400); }
.cell-muted { color: var(--ink-300); }
.rate.is-warn { color: var(--warning); font-weight: 600; }
.rate.is-danger { color: var(--danger); font-weight: 600; }
.is-warn { color: var(--warning); font-weight: 600; }
.is-brand { color: var(--brand-600); font-weight: 600; }
.go { color: var(--ink-300); }
:deep(.is-clickable) { cursor: pointer; }
:deep(.el-table) { font-size: 14px; }
:deep(.el-table .el-table__cell) { padding: 12px 0; }

.sig { margin-right: 4px; }

/* 个人抽屉 */
.stu-drawer :deep(.el-drawer__body) { padding: 0; display: flex; flex-direction: column; }

/* 请假记录里的时段固定两行，第二行缩进对齐，避免 Element 默认把长字符串硬折行 */
.slot-range { display: flex; flex-direction: column; gap: 2px; line-height: 1.45;
  font-variant-numeric: tabular-nums; white-space: nowrap; font-size: 13px; }
.slot-range__to { color: var(--ink-500, #7a8494); }
.stu-head {
  display: flex; align-items: center; gap: 12px;
  padding: 16px 22px; border-bottom: 1px solid var(--line-light); flex: none;
}
.stu-avatar { background: var(--brand-gradient); color: #fff; font-weight: 600; font-size: 15px; flex: none; }
.stu-who { flex: 1; min-width: 0; }
.stu-name { display: flex; align-items: center; gap: 8px; font-size: 16px; font-weight: 650; color: var(--ink-900); }
.stu-meta { font-size: 12.5px; color: var(--ink-500); margin-top: 2px; }
.stu-close {
  width: 30px; height: 30px; border: 1px solid var(--line); border-radius: 8px;
  background: var(--surface); color: var(--ink-500); cursor: pointer; flex: none;
  display: flex; align-items: center; justify-content: center;
}
.stu-close:hover { background: var(--bg-hover); color: var(--ink-900); }
.stu-body { flex: 1; overflow-y: auto; padding: 16px 20px 26px; display: flex; flex-direction: column; gap: 18px; }
.stu-loading { height: 100%; }

.stu-stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 1px; background: var(--line-light); border-radius: var(--radius-sm); overflow: hidden; }
.stu-stat { background: var(--surface); padding: 12px 14px; display: flex; flex-direction: column; gap: 2px; }
.stu-stat b { font-size: 19px; font-weight: 650; color: var(--ink-900); font-variant-numeric: tabular-nums; }
.stu-stat span { font-size: 12.5px; color: var(--ink-500); }

.stu-block { border-top: 1px solid var(--line-light); padding-top: 14px; }
.stu-block__title { display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap; font-size: 14px; font-weight: 600; color: var(--ink-800); margin-bottom: 10px; }
.stu-scope-note { margin: 14px 0 0; padding: 10px 12px; border-radius: var(--radius-sm); background: var(--bg-subtle); color: var(--ink-500); font-size: 13px; line-height: 1.7; }
.stu-block__hint { font-size: 12.5px; font-weight: 400; color: var(--ink-400); }

.cmp-row { display: grid; grid-template-columns: 66px 1fr 62px; align-items: center; gap: 10px; padding: 5px 0; }
.cmp-label { font-size: 13px; color: var(--ink-600); }
.cmp-bars { display: flex; flex-direction: column; gap: 4px; }
.cmp-bar { position: relative; height: 18px; border-radius: 4px; background: var(--bg-subtle); overflow: hidden; }
.cmp-bar i { position: absolute; inset: 0 auto 0 0; background: var(--brand-200); border-radius: 4px; }
.cmp-bar i.is-me { background: var(--brand-500); }
.cmp-bar b { position: absolute; left: 8px; top: 0; line-height: 18px; font-size: 10.5px; font-weight: 600; color: var(--ink-900); white-space: nowrap; }
.cmp-rank { font-size: 12.5px; color: var(--ink-400); text-align: right; }

.sig-list { margin: 0; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 8px; }
.sig-list li { display: flex; flex-direction: column; gap: 1px; padding: 8px 10px; background: var(--warning-soft); border-radius: 8px; }
.sig-name { font-size: 13px; font-weight: 650; color: var(--warning); }
.sig-reason { font-size: 12.5px; color: var(--ink-600); }

@media (max-width: 768px) {
  .ledger-bar { flex-wrap: wrap; }
  .ledger-bar__note { display: none; }
  .stu-stats { grid-template-columns: repeat(2, 1fr); }
}
</style>
