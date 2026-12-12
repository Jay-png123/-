<template>
  <div class="page-enter">
    <PageHeader title="个人中心" />

    <el-alert v-if="forced" type="warning" :closable="false" show-icon class="force-tip"
              title="首次登录需要修改密码" description="修改成功后才能使用其他功能。" />

    <div class="stack">
      <!-- 身份条：全页唯一一处展示姓名与学号/工号 -->
      <section class="panel identity">
        <el-avatar :size="56" class="avatar">{{ initial }}</el-avatar>
        <div class="who">
          <div class="name">
            {{ info.realName }}
            <el-tag v-for="(r, i) in info.roleNames" :key="i" size="small" class="role">{{ r }}</el-tag>
          </div>
          <div class="sub">{{ idLabel }} {{ idValue }}</div>
          <!-- 档案字段：学院 / 专业 / 年级 / 班级，一次说清"我是在哪个培养单元里的谁" -->
          <div v-if="facts.length" class="facts">
            <span v-for="f in facts" :key="f.label" class="fact">
              <span class="fact__label">{{ f.label }}</span>
              <span class="fact__value">{{ f.value }}</span>
            </span>
          </div>
          <div v-if="scopeLine" class="sub">{{ scopeLine }}</div>
        </div>
        <div class="identity-actions">
          <el-button @click="dialog = true">修改密码</el-button>
        </div>
      </section>

      <!-- 学生：请假概览 + 最近记录 -->
      <section v-if="isStudent" class="panel">
        <header class="panel__head">
          <div>
            <div class="panel__title">我的请假</div>
            <div class="panel__desc">审批中 {{ stats.pending }} · 已批准 {{ stats.approved }} · 已销假 {{ stats.completed }}</div>
          </div>
          <div class="panel__actions">
            <el-button link type="primary" @click="router.push('/my')">
              全部记录<el-icon class="btn-arrow"><ArrowRight /></el-icon>
            </el-button>
          </div>
        </header>

        <!-- 个人 vs 班级对比：只展示聚合值，接口不出任何同学明细 -->
        <div v-if="cmp" class="cmp-block">
          <div class="cmp-head">
            <span class="cmp-title">本学期请假对比</span>
            <span class="cmp-sub">与全班 {{ cmp.studentCount }} 名同学比较 · 自 {{ cmp.termStart }} 起</span>
          </div>
          <div v-for="m in cmpRows" :key="m.label" class="cmp-row">
            <span class="cmp-label">{{ m.label }}</span>
            <div class="cmp-bars">
              <div class="cmp-bar">
                <i :style="{ width: m.mePct + '%' }" class="is-me" />
                <b>我 {{ m.me }}</b>
              </div>
              <div class="cmp-bar is-avg">
                <i :style="{ width: m.avgPct + '%' }" />
                <b>班级均值 {{ m.avg }}</b>
              </div>
            </div>
            <span class="cmp-note">{{ m.note }}</span>
          </div>
        </div>

        <div v-if="recent.length" class="rows">
          <article
            v-for="row in recent"
            :key="row.id"
            class="row-item is-hoverable"
            @click="router.push({ path: '/my', query: { id: row.id } })"
          >
            <div class="row-item__main">
              <div class="row-item__title">
                {{ row.typeName }}
                <StatusTag :status="row.status" size="small" />
              </div>
              <div class="row-item__meta">
                <span>{{ slotText(row) }}</span>
                <span class="sep">·</span>
                <span>{{ formatDays(row) }}</span>
              </div>
            </div>
            <div class="row-item__side">
              <el-icon class="row-item__go"><ArrowRight /></el-icon>
            </div>
          </article>
        </div>
        <EmptyState v-else icon="DocumentAdd" title="还没有请假记录" desc="需要离校时点右上角新建请假。">
          <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
        </EmptyState>
      </section>

      <!-- 教职工：职责范围 + 课程 -->
      <section v-if="!isStudent" class="panel">
        <header class="panel__head">
          <div>
            <div class="panel__title">{{ scopeTitle }}</div>
            <div class="panel__desc">数据授权范围决定你能查看的班级、学院与楼栋</div>
          </div>
          <div class="panel__actions">
            <el-button v-if="canScopeBoard" link type="primary" @click="router.push('/scope-board')">
              查看班级名册<el-icon class="btn-arrow"><ArrowRight /></el-icon>
            </el-button>
          </div>
        </header>

        <div v-if="hasScope" class="scope-block">
          <div v-if="info.classes?.length" class="scope-row">
            <span class="scope-label">班级</span>
            <div class="scope-tags">
              <el-tag v-for="c in info.classes" :key="c.id">{{ c.name }}</el-tag>
            </div>
          </div>
          <div v-if="info.colleges?.length" class="scope-row">
            <span class="scope-label">学院</span>
            <div class="scope-tags">
              <el-tag v-for="c in info.colleges" :key="c.id" type="success">{{ c.name }}</el-tag>
            </div>
          </div>
          <div v-if="info.buildings?.length" class="scope-row">
            <span class="scope-label">楼栋</span>
            <div class="scope-tags">
              <el-tag v-for="b in info.buildings" :key="b" type="warning">{{ b }}</el-tag>
            </div>
          </div>
        </div>

        <el-table v-if="info.courses?.length" :data="info.courses">
          <el-table-column prop="name" label="课程" min-width="140" />
          <el-table-column label="上课时间" width="160">
            <template #default="{ row }">周{{ weekdays[row.weekday] }} 第{{ row.startPeriod }}-{{ row.endPeriod }}节</template>
          </el-table-column>
          <el-table-column prop="classroom" label="教室" width="110" />
          <el-table-column prop="className" label="班级" min-width="140" />
        </el-table>

        <EmptyState
          v-if="!hasScope && !info.courses?.length"
          icon="User"
          title="暂无职责范围"
          desc="请联系管理员配置班级、学院或楼栋范围后再查看业务数据。"
        />
      </section>
    </div>

    <el-dialog v-model="dialog" :title="forced ? '首次登录：修改密码' : '修改密码'" width="400px"
               :show-close="!forced" :close-on-click-modal="false" :close-on-press-escape="!forced">
      <el-form label-position="top">
        <el-form-item label="原密码">
          <el-input v-model="form.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="form.newPassword" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input v-model="form.confirm" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="!forced" @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getProfile, changePassword } from '../api/profile'
import { myRequests, mySummary, myComparison } from '../api/leave'
import { useUserStore } from '../store/user'
import PageHeader from '../components/PageHeader.vue'
import StatusTag from '../components/StatusTag.vue'
import EmptyState from '../components/EmptyState.vue'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'

const store = useUserStore()
const router = useRouter()
const info = ref({})
const dialog = ref(false)
const saving = ref(false)
const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']

const initial = computed(() => (info.value.realName || '?').slice(0, 1))
const forced = computed(() => store.user?.mustChangePassword === true)
const roles = computed(() => info.value.roles || [])
const isStudent = computed(() => roles.value.includes('STUDENT'))
const isAdmin = computed(() => roles.value.includes('ADMIN') && roles.value.length === 1)

/** 学生显示学号，管理员显示账号，其余教职工显示工号（当前用工号即登录账号）。 */
const idLabel = computed(() => (isStudent.value ? '学号' : (isAdmin.value ? '账号' : '工号')))
const idValue = computed(() => {
  if (isStudent.value) return info.value.studentNo || '—'
  return info.value.username || '—'
})

const hasScope = computed(() =>
  !!(info.value.classes?.length || info.value.colleges?.length || info.value.buildings?.length))

const SCOPE_ROLE_CODES = ['COUNSELOR', 'ATTENDANCE', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE', 'ADMIN']
const canScopeBoard = computed(() =>
  SCOPE_ROLE_CODES.some((r) => roles.value.includes(r))
  && (info.value.classes?.length || info.value.colleges?.length))

/** 卡片标题按角色取名：辅导员/考勤看班级，查寝看楼栋，教师看课程。 */
const scopeTitle = computed(() => {
  if (info.value.courses?.length && !hasScope.value) return '我的课程'
  if (info.value.buildings?.length && !info.value.classes?.length && !info.value.colleges?.length) return '我的楼栋'
  return '我的班级'
})

/** 身份条下的一句职责摘要，替代原先平铺在表格里的重复字段。 */
const scopeLine = computed(() => {
  if (isStudent.value) return ''
  const parts = []
  if (info.value.collegeName) parts.push(info.value.collegeName)
  if (info.value.classes?.length) parts.push(info.value.classes.length + ' 个班级')
  if (info.value.colleges?.length) parts.push(info.value.colleges.length + ' 个学院')
  if (info.value.buildings?.length) parts.push(info.value.buildings.length + ' 栋楼')
  if (info.value.courses?.length) parts.push(info.value.courses.length + ' 门课程')
  return parts.join(' · ')
})

/**
 * 档案字段：学生身份要一次说清"哪个学院、什么专业、几年级、哪个班"。
 *
 * <p>后端 /api/profile 已返回 collegeName / majorName / grade / className，
 * 这里只做展示；缺值的字段直接不显示，不占位也不显示"—"。
 */
const facts = computed(() => {
  if (!isStudent.value) return []
  const src = [
    { label: '学院', value: info.value.collegeName },
    { label: '专业', value: info.value.majorName },
    { label: '年级', value: info.value.grade ? info.value.grade + ' 级' : null },
    { label: '班级', value: info.value.className }
  ]
  return src.filter((f) => f.value)
})

const stats = reactive({ pending: 0, approved: 0, completed: 0 })
const recent = ref([])
// 个人 vs 班级对比（本学期聚合）；加载失败静默隐藏，不影响资料页其余内容
const cmp = ref(null)

/**
 * 三项指标的对比条数据：条宽按"我的值 vs 班级均值"的相对比例，
 * 文案直接给出"严格高于我的同学占比"，学生不需要懂百分位也能读懂。
 */
const cmpRows = computed(() => {
  if (!cmp.value) return []
  const items = [
    { label: '请假次数', me: cmp.value.me.count, avg: cmp.value.avg.count, morePct: cmp.value.moreCountPct },
    { label: '请假天数', me: cmp.value.me.days, avg: cmp.value.avg.days, morePct: cmp.value.moreDaysPct },
    { label: '请假节数', me: cmp.value.me.periods, avg: cmp.value.avg.periods, morePct: cmp.value.morePeriodsPct }
  ]
  return items.map((x) => {
    const max = Math.max(x.me, x.avg, 1)
    return {
      label: x.label,
      me: x.me,
      avg: x.avg,
      mePct: Math.max(4, Math.round((x.me / max) * 100)),
      avgPct: Math.max(4, Math.round((x.avg / max) * 100)),
      note: x.morePct > 0 ? `${x.morePct}% 的同学高于我` : '不高于班里任何同学'
    }
  })
})

function slotText(row) { return formatLeaveRange(row) }

async function load() {
  const res = await getProfile()
  info.value = res.data || {}
  if (isStudent.value) {
    try {
      const [listRes, summaryRes] = await Promise.all([myRequests(), mySummary()])
      const list = listRes.data?.items || []
      // 统计走服务端全量口径，最近记录仍取列表前 4 条
      const s = summaryRes.data || {}
      stats.pending = s.pending || 0
      stats.approved = s.approved || 0
      stats.completed = s.completed || 0
      recent.value = list.slice(0, 4)
    } catch (e) {
      // 统计失败不影响资料展示
    }
    try {
      const cmpRes = await myComparison()
      cmp.value = cmpRes.data || null
    } catch (e) {
      // 对比接口失败（如非班级学生）静默隐藏
    }
  }
}

async function submit() {
  if (form.newPassword !== form.confirm) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  saving.value = true
  try {
    const res = await changePassword(form.oldPassword, form.newPassword)
    // 服务端会签发新令牌（不再带“需改密”标记），前端必须替换，否则仍被拦在改密页
    if (res.data?.token) store.setToken(res.data.token)
    store.clearMustChange()
    ElMessage.success('密码已修改')
    dialog.value = false
    form.oldPassword = ''
    form.newPassword = ''
    form.confirm = ''
    if (res.data?.token) router.push('/')
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  try {
    await load()
  } finally {
    // 资料接口失败不阻断首登改密弹窗，避免 forced 账号被锁在空白页。
    if (forced.value) dialog.value = true
  }
})
</script>

<style scoped>
.force-tip { margin-bottom: 16px; border-radius: var(--radius); }
.btn-arrow { margin-left: 4px; }
.sep { color: var(--ink-300); }

/* 身份条：一个面板，一行信息 */
.identity {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 20px;
  flex-wrap: wrap;
}
.avatar { background: var(--brand-gradient); font-size: 20px; font-weight: 600; flex: none; }
.who { flex: 1 1 auto; min-width: 0; }
.name {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: -.01em;
  color: var(--ink-900);
}
.role { margin: 0; }
.sub { color: var(--ink-500); font-size: 12.5px; margin-top: 3px; }
.identity-actions { flex: none; }

/* 档案字段：标签 + 值，成组排布 */
.facts { display: flex; flex-wrap: wrap; gap: 6px 10px; margin-top: 8px; }
.fact {
  display: inline-flex;
  align-items: baseline;
  gap: 5px;
  padding: 2px 9px;
  border: 1px solid var(--line-light);
  border-radius: 999px;
  background: var(--bg-subtle);
  font-size: 12.5px;
}
.fact__label { color: var(--ink-400); }
.fact__value { color: var(--ink-800); font-weight: 600; }

/* 个人 vs 班级对比条 */
.cmp-block {
  padding: 14px 20px 18px;
  border-bottom: 1px solid var(--line-light);
  background: var(--bg-subtle);
}
.cmp-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 12px; }
.cmp-title { font-size: 13px; font-weight: 600; color: var(--ink-800); }
.cmp-sub { font-size: 11.5px; color: var(--ink-400); }
.cmp-row {
  display: grid;
  grid-template-columns: 64px 1fr auto;
  align-items: center;
  gap: 12px;
  padding: 6px 0;
}
.cmp-label { font-size: 12.5px; color: var(--ink-600); }
.cmp-bars { display: flex; flex-direction: column; gap: 4px; }
.cmp-bar { position: relative; height: 16px; border-radius: 4px; background: var(--surface); overflow: hidden; }
.cmp-bar i {
  position: absolute; inset: 0 auto 0 0;
  background: var(--brand-200);
  border-radius: 4px;
}
.cmp-bar i.is-me { background: var(--brand-500); }
.cmp-bar b {
  position: absolute; left: 8px; top: 0; line-height: 16px;
  font-size: 10.5px; font-weight: 600; color: var(--ink-900); white-space: nowrap;
}
.cmp-note { font-size: 11.5px; color: var(--ink-400); white-space: nowrap; }
@media (max-width: 640px) {
  .cmp-row { grid-template-columns: 56px 1fr; }
  .cmp-note { grid-column: 2; }
}

/* 职责范围：标签行 */
.scope-block { padding: 16px 20px; border-bottom: 1px solid var(--line-light); }
.scope-row { display: flex; align-items: flex-start; gap: 12px; padding: 5px 0; }
.scope-label { width: 40px; flex: none; font-size: 12.5px; color: var(--ink-500); line-height: 24px; }
.scope-tags { display: flex; flex-wrap: wrap; gap: 6px; }

@media (max-width: 640px) {
  .identity { gap: 12px; }
  .identity-actions { width: 100%; }
  .identity-actions .el-button { width: 100%; }
}
</style>
