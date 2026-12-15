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
        <EmptyState v-else icon="DocumentAdd" title="还没有请假记录">
          <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
        </EmptyState>
      </section>

      <!-- 学生：本学期本人 vs 同班（只给三项指标与班均，不给他人明细与名次） -->
      <section v-if="isStudent" class="panel">
        <header class="panel__head">
          <div>
            <div class="panel__title">本学期：我 vs 同班</div>
            <div class="panel__desc">{{ compareDesc }}</div>
          </div>
        </header>
        <div v-if="compare" class="cmp-table">
          <div class="cmp-head">
            <span>指标</span><span>本人</span><span>同班均值</span><span>相对位置</span>
          </div>
          <div v-for="row in compareRows" :key="row.key" class="cmp-line">
            <span class="cmp-name">{{ row.label }}</span>
            <span class="cmp-me">{{ row.me }}<em>{{ row.unit }}</em></span>
            <span>{{ row.avg == null ? '—' : row.avg + row.unit }}</span>
            <span :class="['cmp-pos', row.pos ? `is-${row.pos}` : '']">{{ row.posText }}</span>
          </div>
        </div>
        <p v-else-if="compareError" class="cmp-note">同班比较加载失败，稍后再试。</p>
        <p v-else class="cmp-note">正在汇总本学期数据…</p>
        <p class="cmp-privacy">只展示你的三项指标与同班均值，不含其他同学的任何记录、姓名或名次；同班有效样本少于 5 人时不做比较。</p>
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

const SCOPE_ROLE_CODES = ['COUNSELOR', 'ATTENDANCE', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE']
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

/** 本学期岗位对照：接口只回本人三项 + 同班均值 + 相对位置。 */
const compare = ref(null)
const compareError = ref(false)

const POS_TEXT = { above: '高于班均', near: '接近班均', below: '低于班均' }
const compareRows = computed(() => {
  const c = compare.value
  if (!c) return []
  const me = c.me || {}
  const avg = c.avg || {}
  const pos = c.position || {}
  return [
    { key: 'count', label: '请假次数', unit: ' 次', me: me.count ?? 0, avg: avg.count },
    { key: 'days', label: '累计天数', unit: ' 天', me: me.days ?? 0, avg: avg.days },
    { key: 'periods', label: '涉及节数', unit: ' 节', me: me.periods ?? 0, avg: avg.periods }
  ].map((r) => ({ ...r, pos: pos[r.key] || null, posText: POS_TEXT[pos[r.key]] || '—' }))
})

const compareDesc = computed(() => {
  const c = compare.value
  if (!c) return '统计本学期已批准的请假，与同班均值比较相对位置。'
  if (!c.comparable) return `${c.note || '样本不足'}（本学期 ${c.termStart} 起）`
  return `${c.note}（本学期 ${c.termStart} 起，均值保留一位小数）`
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
      compare.value = (await myComparison()).data
    } catch (e) {
      compareError.value = true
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

onMounted(() => {
  if (forced.value) {
    dialog.value = true
    return
  }
  load().catch(() => {})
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
.sub { color: var(--ink-500); font-size: 13.5px; margin-top: 3px; }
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
  font-size: 13.5px;
}
.fact__label { color: var(--ink-400); }
.fact__value { color: var(--ink-800); font-weight: 600; }

/* 职责范围：标签行 */
.scope-block { padding: 16px 20px; border-bottom: 1px solid var(--line-light); }
.scope-row { display: flex; align-items: flex-start; gap: 12px; padding: 5px 0; }
.scope-label { width: 42px; flex: none; font-size: 13.5px; color: var(--ink-500); line-height: 24px; }
.scope-tags { display: flex; flex-wrap: wrap; gap: 6px; }
/* 本学期 vs 同班：四列固定宽度，数字右对齐便于纵向比对 */
.cmp-table { border: 1px solid var(--line-light); border-radius: var(--radius-sm); overflow: hidden; }
.cmp-head, .cmp-line { display: grid; grid-template-columns: 1.2fr 1fr 1fr 1fr; align-items: center; gap: 8px; padding: 10px 14px; font-variant-numeric: tabular-nums; }
.cmp-head { background: var(--bg-subtle); font-size: 13px; color: var(--ink-500); }
.cmp-line { border-top: 1px solid var(--line-light); font-size: 14px; }
.cmp-name { color: var(--ink-700); }
.cmp-me { font-weight: 600; color: var(--ink-900); }
.cmp-me em { font-style: normal; font-weight: 400; font-size: 12px; color: var(--ink-500); }
.cmp-pos { font-size: 13px; color: var(--ink-500); }
.cmp-pos.is-above { color: var(--warning, #b7791f); }
.cmp-pos.is-below { color: var(--success, #2f7d5b); }
.cmp-note { color: var(--ink-500); font-size: 13.5px; }
.cmp-privacy { margin: 12px 0 0; color: var(--ink-500); font-size: 12.5px; line-height: 1.7; }
@media (max-width: 640px) {
  .cmp-head, .cmp-line { grid-template-columns: 1.1fr .9fr .9fr 1.1fr; gap: 4px; padding: 9px 10px; font-size: 13px; }
}

@media (max-width: 640px) {
  .identity { gap: 12px; }
  .identity-actions { width: 100%; }
  .identity-actions .el-button { width: 100%; }
}
</style>
