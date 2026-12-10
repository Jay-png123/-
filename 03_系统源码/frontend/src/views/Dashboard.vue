<template>
  <!-- 学生：待办工作台。首页只回答一个问题——“现在我该做什么”，浏览历史交给“我的请假”。 -->
  <div v-if="isStudent" class="dash">
    <section class="hero">
      <div class="hero-text">
        <p class="hello">{{ greeting }}</p>
        <h2 class="headline">{{ headline }}</h2>
        <p class="sub">{{ subline }}</p>
      </div>
      <el-button class="cta" type="primary" size="large" @click="router.push('/apply')">
        <el-icon><Plus /></el-icon>
        <span>新建请假</span>
      </el-button>
    </section>

    <el-skeleton v-if="loading" class="panel" :rows="4" animated />

    <section v-else-if="failed" class="panel empty">
      <p>请假数据加载失败，请检查网络后重试。</p>
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </section>

    <template v-else>
      <section v-if="todos.length" class="panel">
        <header class="panel-head">
          <h3>需要你处理</h3>
          <span class="count">{{ todos.length }}</span>
        </header>
        <div class="todo-grid">
          <article
            v-for="r in todos"
            :key="r.id"
            class="todo"
            :class="r.status === 'RETURNED' ? 'is-returned' : 'is-checkin'"
          >
            <div class="todo-top">
              <el-tag :type="r.status === 'RETURNED' ? 'warning' : 'danger'" effect="plain" size="small">
                {{ r.status === 'RETURNED' ? '退回补充' : '待销假' }}
              </el-tag>
              <span class="type">{{ r.typeName || '请假' }}</span>
              <span class="no">{{ r.requestNo }}</span>
            </div>
            <p class="when">{{ slotText(r) }}</p>
            <p class="hint" :title="hintOf(r)">{{ hintOf(r) }}</p>
            <div class="ops">
              <el-button v-if="r.status === 'RETURNED'" type="primary" size="small" @click="onResubmit(r)">
                修改并重新提交
              </el-button>
              <el-button v-else-if="r.offCampus === 'YES'" type="primary" size="small" @click="openCheckIn(r)">确认返校</el-button>
              <el-button link size="small" @click="router.push('/my')">查看详情</el-button>
            </div>
          </article>
        </div>
      </section>

      <section class="panel">
        <header class="panel-head">
          <h3>进行中</h3>
          <el-button v-if="stats.length" link type="primary" class="more" @click="router.push('/my')">
            全部记录<el-icon><ArrowRight /></el-icon>
          </el-button>
        </header>
        <div v-if="stats.length" class="stats">
          <div v-for="s in stats" :key="s.key" class="stat" :class="`s-${s.key}`"
               role="button" tabindex="0" :aria-label="`查看${s.label}记录`"
               @click="router.push('/my')" @keydown.enter="router.push('/my')">
            <span class="num">{{ s.value }}</span>
            <span class="label">{{ s.label }}</span>
          </div>
        </div>
        <p v-else class="empty-line">{{ emptyLine }}</p>
      </section>
    </template>

    <el-dialog v-model="checkInDialog" title="确认返校" width="460px">
      <el-form label-width="96px">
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

  <!-- 其他角色：工作台概览（统计卡 + 入口卡片） -->
  <div v-else class="dash">
    <section class="hero">
      <div class="hero-text">
        <p class="hello">{{ greeting }}</p>
        <h2 class="headline">{{ headline }}</h2>
        <p class="sub">{{ subline }}</p>
      </div>
    </section>

    <section v-if="overviewCards.length" class="overview-grid">
      <article
        v-for="c in overviewCards"
        :key="c.key"
        class="overview-card"
        :class="`oc-${c.tone}`"
        role="button"
        tabindex="0"
        :aria-label="c.label"
        @click="router.push(c.to)"
        @keydown.enter="router.push(c.to)"
      >
        <div class="oc-icon"><el-icon><component :is="c.icon" /></el-icon></div>
        <div class="oc-body">
          <div class="oc-num">{{ c.value }}</div>
          <div class="oc-label">{{ c.label }}</div>
        </div>
      </article>
    </section>

    <section class="panel">
      <header class="panel-head"><h3>常用入口</h3></header>
      <div class="entry-grid">
        <el-button v-if="isApprover" type="primary" plain @click="router.push('/pending')">审批待办</el-button>
        <el-button v-if="isCounselor" plain @click="router.push('/check-in-pending')">销假待办</el-button>
        <el-button v-if="isLecturer" type="primary" plain @click="router.push('/teacher-schedule')">我的课程</el-button>
        <el-button v-if="isDorm" type="primary" plain @click="router.push('/dorm')">查寝名单</el-button>
        <el-button v-if="isAttendance" type="primary" plain @click="router.push('/attendance')">考勤查询</el-button>
        <el-button v-if="isManager" type="primary" plain @click="router.push('/manager-stats')">学院统计</el-button>
        <el-button v-if="isAdmin" plain @click="router.push('/admin')">管理后台</el-button>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store/user'
import { checkInRequest, myRequests } from '../api/leave'
import { getBadges } from '../api/profile'
import { fmtMinute, nowInput, roleLabel } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const store = useUserStore()
const router = useRouter()

const isStudent = computed(() => store.role === 'STUDENT')
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isLecturer = computed(() => store.role === 'TEACHER')
const isDorm = computed(() => store.role === 'DORM')
const isAttendance = computed(() => store.role === 'ATTENDANCE')
const isManager = computed(() => store.role === 'MANAGER')
const isAdmin = computed(() => store.role === 'ADMIN')

const list = ref([])
const loading = ref(true)
const failed = ref(false)
const badges = ref({ pending: 0, checkIn: 0, overdue: 0, archivable: 0, teacherCourses: 0, teacherTodayLeaving: 0 })

async function load() {
  loading.value = true
  failed.value = false
  try {
    const res = await myRequests()
    list.value = res.data?.items || []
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

onMounted(() => {
  if (isStudent.value) load()
  else { loading.value = false; loadBadges() }
})

/** 其他角色首页统计卡：按角色取对应待办数量。 */
const overviewCards = computed(() => {
  const cards = []
  if (isApprover.value) {
    cards.push({ key: 'pending', label: '审批待办', value: badges.value.pending, to: '/pending', icon: 'Checked', tone: 'primary' })
  }
  if (isCounselor.value) {
    cards.push({ key: 'checkin', label: '待核验', value: badges.value.checkIn, to: '/check-in-pending', icon: 'Clock', tone: 'warning' })
    cards.push({ key: 'overdue', label: '逾期未销假', value: badges.value.overdue, to: '/check-in-pending', icon: 'AlarmClock', tone: 'danger' })
  }
  if (isLecturer.value) {
    cards.push({ key: 'courses', label: '承担课程', value: badges.value.teacherCourses, to: '/teacher-schedule', icon: 'Reading', tone: 'primary' })
    cards.push({ key: 'todayLeaving', label: '当天请假学生', value: badges.value.teacherTodayLeaving, to: '/teacher-schedule', icon: 'UserFilled', tone: 'warning' })
  }
  if (isAdmin.value) {
    cards.push({ key: 'archivable', label: '待归档', value: badges.value.archivable, to: '/admin', icon: 'FolderOpened', tone: 'success' })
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

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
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

// ---------- 进行中统计 ----------
const stats = computed(() => {
  const pending = list.value.filter((r) => r.status === 'PENDING')
  const upcoming = list.value.filter((r) => r.status === 'APPROVED' && !started(r) && !ended(r))
  const onLeave = list.value.filter(
    (r) => (r.status === 'ON_LEAVE' || (r.status === 'APPROVED' && started(r))) && !ended(r)
  )
  const waiting = list.value.filter(verifying)
  return [
    { key: 'pending', label: '审批中', value: pending.length },
    { key: 'upcoming', label: '待开始', value: upcoming.length },
    { key: 'onleave', label: '休假中', value: onLeave.length },
    { key: 'verifying', label: '待核验', value: waiting.length }
  ].filter((s) => s.value > 0)
})

const pendingReviewer = computed(() => {
  const first = list.value.find((r) => r.status === 'PENDING')
  return first?.currentApproverRoleCode ? roleLabel(first.currentApproverRoleCode) : ''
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

const headline = computed(() => {
  if (!isStudent.value) return roleHeadline.value
  if (loading.value) return '正在读取你的请假状态…'
  if (failed.value) return '暂时读不到请假数据'
  if (todos.value.length) return `你有 ${todos.value.length} 件事需要处理`
  if (list.value.some(verifying)) return '返校已确认，正在等辅导员核验'
  if (stats.value.length) return '当前没有待办'
  return list.value.length ? '当前没有进行中的请假' : '还没有提交过请假'
})

/** 其他角色首页标题：按待办数量给出提示。 */
const roleHeadline = computed(() => {
  const total = overviewCards.value.reduce((n, c) => n + c.value, 0)
  if (isLecturer.value) return '我的课程与当天请假学生'
  if (isDorm.value) return '我的楼栋与在寝情况'
  return total > 0 ? `你有 ${total} 项待办需要处理` : '当前没有待办事项'
})

const subline = computed(() => {
  if (!isStudent.value) return roleSubline.value
  if (loading.value || failed.value) return ''
  if (todos.value.length) return '处理完成后会自动从首页消失。'
  if (list.value.some(verifying)) return '核验通过后状态会变成「已销假」，不用重复提交。'
  if (stats.value.length) {
    return pendingReviewer.value ? `审批中的单子当前在${pendingReviewer.value}环节。` : '需要离开学校时，从右上角新建请假。'
  }
  return list.value.length ? '需要销假、续假或看审批记录，去「我的请假」。' : '需要离校时，从右上角「新建请假」开始。'
})

const roleSubline = computed(() => {
  if (isLecturer.value) return '按课表查看当天请假学生与节次。'
  if (isDorm.value) return '按楼栋房间查看当天在寝与请假情况。'
  return '待办会显示在下方统计卡中，点击即可进入处理。'
})

const emptyLine = computed(() => {
  if (!list.value.length) return '提交申请后，这里会显示审批进度和剩余天数。'
  if (list.value.some(verifying)) return '已确认返校的申请正在等待辅导员核验。'
  return '当前没有进行中的请假，历史记录在「我的请假」里。'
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
.dash {
  max-width: 1280px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
  --ink: var(--app-text);
  --muted: #6b7789;
  --line: #e9eef5;
}

/* ---------- 顶部状态条 ---------- */
.hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
  padding: 22px 24px;
  border: 1px solid #e3ecf8;
  border-radius: 14px;
  background: linear-gradient(115deg, #eef4ff 0%, #f6f9ff 52%, #eefaf3 100%);
}
.hero-text { min-width: 0; }
.hello {
  margin: 0;
  font-size: 13px;
  color: var(--muted);
  letter-spacing: .5px;
}
.headline {
  margin: 6px 0 6px;
  font-size: 22px;
  line-height: 1.35;
  font-weight: 600;
  color: var(--ink);
}
.sub { margin: 0; font-size: 13px; color: var(--muted); }
.cta { flex: none; box-shadow: 0 6px 16px rgba(64, 158, 255, .25); }
.cta .el-icon { margin-right: 6px; }

/* ---------- 面板 ---------- */
.panel {
  padding: 18px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: #fff;
}
.panel.empty { text-align: center; padding: 36px 20px; color: var(--muted); }
.panel.empty p { margin: 0 0 14px; }
.panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}
.panel-head h3 { margin: 0; font-size: 15px; font-weight: 600; color: var(--ink); }
.count {
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: 10px;
  background: var(--app-primary-soft);
  color: var(--app-primary);
  font-size: 12px;
  line-height: 20px;
  text-align: center;
}
.more { margin-left: auto; }
.more .el-icon { margin-left: 2px; }

/* ---------- 待办卡 ---------- */
.todo-grid {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
}
.todo {
  padding: 14px 16px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--app-warning);
  border-radius: 10px;
  background: #fffdf8;
}
.todo.is-checkin { border-left-color: var(--app-danger); background: #fff8f8; }
.todo-top {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.todo-top .type { font-size: 14px; font-weight: 600; color: var(--ink); }
.todo-top .no {
  margin-left: auto;
  font-size: 12px;
  color: #6b7789;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 45%;
}
.when { margin: 0 0 6px; font-size: 13px; color: #5b6b82; }
.hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ops { display: flex; align-items: center; gap: 4px; }

/* ---------- 统计 ---------- */
.stats { display: flex; align-items: stretch; gap: 12px; flex-wrap: wrap; }
.stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 92px;
  padding: 10px 16px;
  border-radius: 10px;
  background: #f6f8fb;
  cursor: pointer;
  transition: box-shadow .15s ease, transform .15s ease;
}
.stat:hover {
  box-shadow: var(--app-shadow-hover);
  transform: translateY(-1px);
}
.stat:focus-visible {
  outline: 2px solid var(--app-primary-2);
  outline-offset: 2px;
}
.stat .num { font-size: 22px; font-weight: 600; color: var(--ink); line-height: 1.2; }
.stat .label { font-size: 12px; color: var(--muted); }
.s-pending { background: var(--app-warning-soft); }
.s-pending .num { color: var(--app-warning); }
.s-upcoming { background: #f4f4f5; }
.s-upcoming .num { color: #6b7789; }
.s-onleave { background: var(--app-primary-soft); }
.s-onleave .num { color: var(--app-primary); }
.s-verifying { background: var(--app-success-soft); }
.s-verifying .num { color: var(--app-success); }
.empty-line { margin: 0; font-size: 13px; color: var(--muted); }

.dialog-tip { margin: 0; font-size: 12px; color: var(--muted, #6b7789); }

/* ---------- 其他角色：统计卡与入口 ---------- */
.overview-grid {
  display: grid;
  gap: 16px;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
}
.overview-card {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 20px;
  border: 1px solid var(--line);
  border-radius: var(--app-radius);
  background: var(--app-surface);
  box-shadow: var(--app-shadow);
  cursor: pointer;
  transition: box-shadow .15s ease, transform .15s ease;
}
.overview-card:hover {
  box-shadow: var(--app-shadow-hover);
  transform: translateY(-1px);
}
.oc-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
}
.oc-body { min-width: 0; }
.oc-num { font-size: 24px; font-weight: 600; line-height: 1.2; }
.oc-label { font-size: 13px; color: var(--muted); margin-top: 2px; }
.oc-primary .oc-icon { background: var(--app-primary-soft); color: var(--app-primary); }
.oc-primary .oc-num { color: var(--app-primary); }
.oc-warning .oc-icon { background: var(--app-warning-soft); color: var(--app-warning); }
.oc-warning .oc-num { color: var(--app-warning); }
.oc-danger .oc-icon { background: var(--app-danger-soft); color: var(--app-danger); }
.oc-danger .oc-num { color: var(--app-danger); }
.oc-success .oc-icon { background: var(--app-success-soft); color: var(--app-success); }
.oc-success .oc-num { color: var(--app-success); }

.entry-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

@media (max-width: 720px) {
  .hero { padding: 18px; }
  .headline { font-size: 19px; }
  .cta { width: 100%; }
  .todo-grid { grid-template-columns: 1fr; }
}
</style>
