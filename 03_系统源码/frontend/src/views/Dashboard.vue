<template>
  <div class="page-enter">
    <PageHeader
      :eyebrow="isStudent ? '学生工作台' : '工作台'"
      :title="greeting + '，' + (user?.realName || '同学')"
      :desc="subline"
    >
      <template #actions>
        <el-button v-if="isStudent" @click="router.push('/my')">我的请假</el-button>
        <el-button v-if="isStudent" type="primary" @click="router.push('/apply')">
          <el-icon><Plus /></el-icon>新建请假
        </el-button>
        <el-button v-else-if="isApprover" type="primary" @click="router.push('/pending')">
          进入审批中心<el-icon class="btn-arrow"><ArrowRight /></el-icon>
        </el-button>
      </template>
    </PageHeader>

    <!-- ===================== 学生工作台 ===================== -->
    <template v-if="isStudent">
      <div v-if="loading" class="stack">
        <div class="skeleton" style="height: 92px" />
        <div class="skeleton" style="height: 168px" />
      </div>

      <div v-else-if="failed" class="panel">
        <EmptyState icon="WarningFilled" title="请假数据加载失败" desc="网络或服务异常，请稍后重试。">
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </EmptyState>
      </div>

      <div v-else class="stack">
        <!-- 待办：只在真的有事情要做时出现，占据首屏第一顺位 -->
        <section v-if="todos.length" class="panel todo-panel rise" style="--i: 0">
          <header class="panel__head">
            <span class="ui-icon-badge is-warning"><el-icon><BellFilled /></el-icon></span>
            <div>
              <div class="panel__title">需要你处理</div>
            </div>
            <span class="count-pill">{{ todos.length }}</span>
          </header>

          <div class="rows">
            <article
              v-for="r in todos"
              :key="r.id"
              class="row-item"
              :class="r.status === 'RETURNED' ? 'is-warning' : 'is-danger'"
            >
              <span class="row-icon" :class="r.status === 'RETURNED' ? 'is-warning' : 'is-danger'">
                <el-icon><component :is="r.status === 'RETURNED' ? 'DocumentDelete' : 'AlarmClock'" /></el-icon>
              </span>
              <div class="row-item__main">
                <div class="row-item__title">
                  {{ r.status === 'RETURNED' ? '申请被退回，需补充后重新提交' : '假期已结束，请确认返校' }}
                </div>
                <div class="row-item__meta">
                  <span>{{ r.typeName || '请假' }}</span>
                  <span class="sep">·</span>
                  <span>{{ slotText(r) }}</span>
                </div>
                <div class="todo-hint">{{ hintOf(r) }}</div>
              </div>
              <div class="row-item__side">
                <el-button v-if="r.status === 'RETURNED'" type="primary" size="small" @click="onResubmit(r)">
                  修改并重提
                </el-button>
                <el-button v-else type="primary" size="small" @click="openCheckIn(r)">确认返校</el-button>
                <el-button link size="small" @click="router.push('/my')">详情</el-button>
              </div>
            </article>
          </div>
        </section>

        <MetricStrip :items="kpis" class="rise" style="--i: 1" />

        <section class="panel rise" style="--i: 2">
          <header class="panel__head">
            <div>
              <div class="panel__title">进行中的请假</div>
            </div>
            <div class="panel__actions">
              <el-button link type="primary" @click="router.push('/my')">
                全部记录<el-icon class="btn-arrow"><ArrowRight /></el-icon>
              </el-button>
            </div>
          </header>

          <div v-if="currentList.length" class="rows">
            <article
              v-for="r in currentList"
              :key="r.id"
              class="row-item is-hoverable"
              @click="router.push('/my')"
            >
              <div class="date-chip">
                <b>{{ dayOf(r.startTime) }}</b>
                <span>{{ monthOf(r.startTime) }} 月</span>
              </div>
              <div class="row-item__main">
                <div class="row-item__title">
                  {{ r.typeName || '请假' }}
                  <StatusTag :status="r.status" size="small" />
                </div>
                <div class="row-item__meta">
                  <span>{{ slotText(r) }}</span>
                  <span class="sep">·</span>
                  <span>{{ formatDays(r) }}</span>
                </div>
              </div>
              <div class="row-item__side">
                <span class="leave-stage">
                  {{ r.status === 'PENDING' ? `当前：${roleLabel(r.currentApproverRoleCode) || '—'}` : leaveHint(r) }}
                </span>
                <el-icon class="row-item__go"><ArrowRight /></el-icon>
              </div>
            </article>
          </div>

          <EmptyState
            v-else
            icon="Sunny"
            title="还没有进行中的请假"
            desc="需要离校或不能上课时，提交申请后可以在这里跟踪审批进度。"
          >
            <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
          </EmptyState>

          <footer class="flow-line">
            <span class="flow-label">流程</span>
            <span v-for="(step, i) in flowSteps" :key="step" class="flow-node">
              <span class="flow-step" :class="{ 'is-current': i === flowStep, 'is-done': i < flowStep }">{{ step }}</span>
              <span v-if="i < flowSteps.length - 1" class="flow-sep">→</span>
            </span>
            <span class="flow-status">{{ flowStatus }}</span>
          </footer>
        </section>
      </div>
    </template>

    <!-- ===================== 教职工 / 管理端工作台 ===================== -->
    <template v-else>
      <div class="stack">
        <MetricStrip v-if="overviewCards.length" :items="overviewCards" :columns="Math.min(overviewCards.length, 4)" class="rise" />

        <section class="panel rise" style="--i: 1">
          <header class="panel__head">
            <div>
              <div class="panel__title">最近办理</div>
            </div>
            <div class="panel__actions">
              <el-button v-if="isApprover" link type="primary" @click="router.push('/pending?tab=handled')">
                全部<el-icon class="btn-arrow"><ArrowRight /></el-icon>
              </el-button>
            </div>
          </header>

          <el-table v-if="recentList.length" :data="recentList">
            <el-table-column label="单号" min-width="150">
              <template #default="{ row }"><RequestNo :value="row.requestNo" /></template>
            </el-table-column>
            <el-table-column prop="studentName" label="学生" width="110" />
            <el-table-column prop="typeName" label="假别" width="90" />
            <el-table-column label="结果" width="100">
              <template #default="{ row }">
                <span class="result" :class="resultTone(row.action)">{{ resultLabel(row) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="处理时间" width="150">
              <template #default="{ row }">
                <span class="ui-meta">{{ row.actedAt ? fmtTime(row.actedAt) : '—' }}</span>
              </template>
            </el-table-column>
          </el-table>

          <EmptyState
            v-else
            icon="DocumentChecked"
            title="暂无办理记录"
            :desc="isApprover ? '审批完成后，记录会出现在这里。' : '当前角色没有审批类记录，可从左侧菜单进入对应业务页。'"
          />
        </section>
      </div>
    </template>

    <el-dialog v-model="checkInDialog" title="确认返校" width="440px">
      <el-form label-position="top">
        <el-form-item label="返校时间">
          <el-date-picker
            v-model="checkInForm.actualReturnTime"
            type="datetime"
            placeholder="选择实际返校时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="补充说明">
          <el-input v-model="checkInForm.note" type="textarea" :rows="3" maxlength="500" placeholder="选填" />
        </el-form-item>
      </el-form>
      <p class="dialog-tip">提交后由辅导员核验，核验通过状态才会变成「已销假」。</p>
      <template #footer>
        <el-button @click="checkInDialog = false">取消</el-button>
        <el-button type="primary" :loading="checkInSubmitting" @click="submitCheckIn">提交确认</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store/user'
import { checkInRequest, myRequests, mySummary, handledRequests } from '../api/leave'
import { getBadges } from '../api/profile'
import { fmtTime, nowInput, roleLabel } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'
import PageHeader from '../components/PageHeader.vue'
import MetricStrip from '../components/MetricStrip.vue'
import StatusTag from '../components/StatusTag.vue'
import EmptyState from '../components/EmptyState.vue'
import RequestNo from '../components/RequestNo.vue'

const store = useUserStore()
const router = useRouter()
const user = computed(() => store.user)

const isStudent = computed(() => store.role === 'STUDENT')
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isLecturer = computed(() => store.role === 'TEACHER')
const isDorm = computed(() => store.role === 'DORM')
const isAttendance = computed(() => store.role === 'ATTENDANCE')
const isManager = computed(() => store.role === 'MANAGER')
const isAdmin = computed(() => store.role === 'ADMIN')

const list = ref([])
const summary = ref({ pending: 0, upcoming: 0, onLeave: 0, verifying: 0 })
const loading = ref(true)
const failed = ref(false)
const badges = ref({ pending: 0, checkIn: 0, overdue: 0, archivable: 0, teacherCourses: 0, teacherTodayLeaving: 0 })
/** 审批角色首页最近办理记录（已办前 5 条）。 */
const recentList = ref([])

const RESULT_LABELS = {
  APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充',
  RETURNED: '已返校', NOT_RETURNED: '未返校',
  UNABLE_TO_VERIFY: '无法核实', DATE_DISCREPANCY: '日期不符'
}
const resultLabel = (row) => RESULT_LABELS[row.action] || row.action || '—'
const resultTone = (action) => (action === 'APPROVE' || action === 'RETURNED' ? 'is-success'
  : action === 'REJECT' ? 'is-danger' : 'is-warning')

async function load() {
  loading.value = true
  failed.value = false
  try {
    const [listRes, summaryRes] = await Promise.all([myRequests(), mySummary()])
    list.value = listRes.data?.items || []
    summary.value = { ...summary.value, ...(summaryRes.data || {}) }
  } catch (e) {
    // 具体错误信息由 axios 拦截器统一提示，这里只需要让页面能重试
    failed.value = true
  } finally {
    loading.value = false
  }
}

async function loadBadges() {
  try {
    const res = await getBadges()
    badges.value = res.data || { pending: 0, checkIn: 0, overdue: 0, archivable: 0 }
  } catch (e) {
    // 红点失败不影响主流程
  }
}

async function loadRecent() {
  try {
    const res = await handledRequests({ page: 1, pageSize: 5 })
    recentList.value = res.data?.items || []
  } catch (e) {
    recentList.value = []
  }
}

onMounted(() => {
  if (isStudent.value) load()
  else {
    loading.value = false
    loadBadges()
    if (isApprover.value) loadRecent()
  }
})

/** 其他角色首页统计卡：按角色取对应待办数量。 */
const overviewCards = computed(() => {
  const cards = []
  if (isApprover.value) {
    cards.push({ key: 'pending', label: '待审批', value: badges.value.pending, to: '/pending', tone: 'warning' })
  }
  if (isCounselor.value) {
    cards.push({ key: 'checkin', label: '待核验', value: badges.value.checkIn, to: '/check-in-pending', tone: 'brand' })
    cards.push({ key: 'overdue', label: '逾期未销假', value: badges.value.overdue, to: '/check-in-pending', tone: 'danger' })
  }
  if (isLecturer.value) {
    cards.push({ key: 'courses', label: '承担课程', value: badges.value.teacherCourses, to: '/teacher-schedule', tone: 'brand' })
    cards.push({ key: 'todayLeaving', label: '当天请假学生', value: badges.value.teacherTodayLeaving, to: '/teacher-schedule', tone: 'warning' })
  }
  if (isAdmin.value) {
    cards.push({ key: 'archivable', label: '待归档', value: badges.value.archivable, to: '/admin', tone: 'success' })
  }
  return cards
})

// ---------- 时间比较 ----------
// 后端返回 "2026-12-10T08:00:00"（本地时间，无时区后缀），new Date 直接按本地时刻解析。
function parseTime(value) {
  if (!value) return null
  const ts = new Date(String(value).replace(' ', 'T')).getTime()
  return Number.isNaN(ts) ? null : ts
}

function slotText(row) { return formatLeaveRange(row) }

function dayOf(value) {
  return String(value || '').slice(8, 10) || '--'
}
function monthOf(value) {
  return String(value || '').slice(5, 7) || '--'
}
const ended = (r) => {
  const end = parseTime(r.endTime)
  return end !== null && end < Date.now()
}

const started = (r) => {
  const start = parseTime(r.startTime)
  return start === null || start <= Date.now()
}

/** 假期已结束但学生还没确认返校。 */
const needsCheckIn = (r) => ['APPROVED', 'ON_LEAVE'].includes(r.status) && ended(r) && !r.checkInStatus

/** 已确认返校、等辅导员核验（申请状态此时仍是 APPROVED/ON_LEAVE）。 */
const verifying = (r) =>
  ['APPROVED', 'ON_LEAVE'].includes(r.status) && ended(r) && !!r.checkInStatus && r.checkInStatus !== 'COMPLETED'

// ---------- 待办 ----------
const todos = computed(() =>
  list.value
    .filter((r) => r.status === 'RETURNED' || needsCheckIn(r))
    .sort((a, b) => {
      // 退回补充必须改，排在待销假前面；同类按假期结束时间先后
      const rank = (r) => (r.status === 'RETURNED' ? 0 : 1)
      if (rank(a) !== rank(b)) return rank(a) - rank(b)
      return (parseTime(a.endTime) || 0) - (parseTime(b.endTime) || 0)
    })
)

function overdueDays(r) {
  const end = parseTime(r.endTime)
  if (end === null) return 0
  return Math.max(0, Math.floor((Date.now() - end) / 86400000))
}

function hintOf(r) {
  if (r.status === 'RETURNED') {
    return `退回原因：${r.rejectReason || '材料需要补充'}`
  }
  const days = overdueDays(r)
  if (days > 0) return `假期已结束 ${days} 天，请尽快确认返校`
  return '假期已结束，请确认是否已返校'
}

// ---------- KPI ----------
/** 指标取服务端全量统计，避免列表只取前 20 条造成数字失真。 */
const stats = computed(() => ({
  pending: summary.value.pending || 0,
  upcoming: summary.value.upcoming || 0,
  onLeave: summary.value.onLeave || 0,
  verifying: summary.value.verifying || 0
}))

const kpis = computed(() => [
  { key: 'pending', label: '审批中', value: stats.value.pending, tone: 'warning', to: '/my?status=PENDING' },
  { key: 'upcoming', label: '待开始', value: stats.value.upcoming, tone: 'brand', to: '/my?status=APPROVED' },
  { key: 'onleave', label: '休假中', value: stats.value.onLeave, tone: 'success', to: '/my?status=ON_LEAVE' },
  { key: 'verifying', label: '待核验', value: stats.value.verifying, tone: 'violet', to: '/my' }
])

/** 进行中的申请：审批中 / 待开始 / 休假中，最多 4 条。 */
const currentList = computed(() => list.value
  .filter((r) => ['PENDING', 'APPROVED', 'ON_LEAVE'].includes(r.status))
  .filter((r) => !ended(r) || r.status === 'PENDING')
  .sort((a, b) => (parseTime(a.startTime) || 0) - (parseTime(b.startTime) || 0))
  .slice(0, 4)
)

function leaveHint(r) {
  if (r.status === 'APPROVED') return started(r) ? '休假中' : '已批准，等待开始'
  if (r.status === 'ON_LEAVE') return '休假中'
  return ''
}

const pendingReviewer = computed(() => {
  const first = list.value.find((r) => r.status === 'PENDING')
  return first?.currentApproverRoleCode ? roleLabel(first.currentApproverRoleCode) : ''
})

/** 工作台流程提示：把学生当前真正要做的事固定在视线范围内。 */
const flowSteps = ['提交申请', '分级审批', '离校与返校', '销假归档']

const flowStep = computed(() => {
  if (todos.value.some((r) => r.status === 'RETURNED')) return 0
  if (stats.value.pending) return 1
  if (stats.value.onLeave || stats.value.verifying || stats.value.upcoming) return 2
  return list.value.length ? 3 : 0
})

const flowStatus = computed(() => {
  if (todos.value.some((r) => r.status === 'RETURNED')) return '请根据退回意见修改后重新提交'
  if (todos.value.some((r) => needsCheckIn(r))) return '假期已结束，请确认返校'
  if (stats.value.pending) return pendingReviewer.value ? `申请正在${pendingReviewer.value}审批` : '申请正在审批流转'
  if (stats.value.onLeave) return '当前处于假期中，返校后记得确认'
  if (stats.value.upcoming) return '申请已批准，按计划出行即可'
  return '提交申请后，系统会自动推进流程'
})

// ---------- 文案 ----------
const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 5) return '凌晨好'
  if (hour < 9) return '早上好'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const subline = computed(() => {
  if (!isStudent.value) return roleSubline.value
  if (loading.value) return '正在读取你的请假状态…'
  if (failed.value) return '请假数据加载失败，请刷新页面重试。'
  if (todos.value.length) return `你有 ${todos.value.length} 件事需要处理，处理完成后会自动从首页消失。`
  if (stats.value.verifying) return '返校已确认，正在等待辅导员核验。'
  if (stats.value.pending) return pendingReviewer.value ? `审批中的申请当前在${pendingReviewer.value}环节。` : '申请正在审批中。'
  if (stats.value.onLeave) return '你当前处于假期中，返校后请记得确认返校。'
  if (list.value.length) return '当前没有进行中的请假，需要时从右上角新建。'
  return '需要离校或不能上课时，从这里发起请假申请。'
})

/** 其他角色首页标题：按待办数量给出提示。 */
const roleSubline = computed(() => {
  if (isLecturer.value) return '按课表查看当天请假学生与节次。'
  if (isDorm.value) return '按楼栋房间查看当天在寝与请假情况。'
  if (isStudent.value) return ''
  const total = overviewCards.value.reduce((n, c) => n + Number(c.value || 0), 0)
  return total > 0 ? `今天有 ${total} 项待办，建议优先处理逾期与待核验事项。` : '当前没有待办事项，可以从左侧菜单查看业务数据。'
})

// ---------- 操作 ----------
function onResubmit(row) {
  router.push({ path: '/apply', query: { resubmit: row.id } })
}

const checkInDialog = ref(false)
const checkInSubmitting = ref(false)
const checkInRow = ref(null)
const checkInForm = reactive({ actualReturnTime: '', note: '' })

function openCheckIn(row) {
  checkInRow.value = row
  checkInForm.actualReturnTime = nowInput()
  checkInForm.note = ''
  checkInDialog.value = true
}

async function submitCheckIn() {
  if (!checkInForm.actualReturnTime) {
    ElMessage.warning('请选择返校时间')
    return
  }
  checkInSubmitting.value = true
  try {
    await checkInRequest(checkInRow.value.id, {
      actualReturnTime: checkInForm.actualReturnTime,
      note: checkInForm.note
    })
    ElMessage.success('已提交，等待辅导员核验')
    checkInDialog.value = false
    await load()
  } finally {
    checkInSubmitting.value = false
  }
}
</script>

<style scoped>
.btn-arrow { margin-left: 4px; }
.sep { color: var(--ink-300); }

.count-pill {
  margin-left: auto;
  min-width: 22px;
  height: 22px;
  padding: 0 7px;
  border-radius: 11px;
  background: var(--warning-soft);
  color: var(--warning);
  font-size: 12px;
  font-weight: 650;
  line-height: 22px;
  text-align: center;
}

.todo-panel { border-color: #f0dcc0; }
.todo-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--ink-500);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.leave-stage { font-size: 12px; color: var(--ink-500); }

.result { font-size: 12px; font-weight: 500; }
.result.is-success { color: var(--success); }
.result.is-danger { color: var(--danger); }
.result.is-warning { color: var(--warning); }

.dialog-tip { margin: 0; font-size: 12px; color: var(--ink-500); }

/* 流程：一行文字状态，替代原来的「请假流程」卡片 */
.flow-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  padding: 12px 20px;
  border-top: 1px solid var(--line-light);
  background: var(--bg-subtle);
  font-size: 11.5px;
  color: var(--ink-500);
}
.flow-label { font-weight: 600; color: var(--ink-600); margin-right: 2px; }
/* 每一步与它后面的箭头绑成一个不可断行单元，窄屏换行时不会留下孤零零的箭头 */
.flow-node { display: inline-flex; align-items: center; gap: 6px; }
.flow-step { padding: 1px 6px; border-radius: 5px; white-space: nowrap; }
.flow-step.is-done { color: var(--ink-400); }
.flow-step.is-current { background: var(--brand-50); color: var(--brand-700); font-weight: 650; }
.flow-sep { color: var(--ink-300); }
.flow-status { margin-left: auto; color: var(--ink-600); }

@media (max-width: 720px) {
  .row-item__side .leave-stage { display: none; }
  .flow-status { margin-left: 0; width: 100%; }
  /* 窄屏换行后箭头容易落在行尾，改为纯 chip 序列，靠间距表达并列关系 */
  .flow-line { gap: 4px 8px; }
  .flow-sep { display: none; }
  .flow-node { gap: 0; }
}
</style>
