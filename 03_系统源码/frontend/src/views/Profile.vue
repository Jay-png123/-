<template>
  <PageShell>
    <el-alert v-if="forced" type="warning" :closable="false" show-icon class="force-tip"
              title="首次登录需要修改密码" description="修改成功后才能使用其他功能。" />

    <div class="grid">
      <section class="col-main">
        <!-- 身份条：全页唯一一处展示姓名与学号/工号，下方表格不再重复 -->
        <el-card class="card">
          <div class="head">
            <el-avatar :size="72" class="avatar">{{ initial }}</el-avatar>
            <div class="who">
              <div class="name">
                {{ info.realName }}
                <el-tag v-for="(r, i) in info.roleNames" :key="i" size="small" class="role">{{ r }}</el-tag>
              </div>
              <div class="sub">{{ idLabel }} {{ idValue }}</div>
              <div v-if="scopeLine" class="sub scope-line">{{ scopeLine }}</div>
            </div>
          </div>

          <el-descriptions v-if="isStudent" :column="2" border class="detail">
            <el-descriptions-item label="学院">{{ info.collegeName || '未分配学院' }}</el-descriptions-item>
            <el-descriptions-item label="年级">{{ info.grade ? info.grade + ' 级' : '—' }}</el-descriptions-item>
            <el-descriptions-item label="班级" :span="2">{{ info.className || '未分配班级' }}</el-descriptions-item>
          </el-descriptions>
          <div v-else-if="info.phone" class="staff-line">联系电话：{{ info.phone }}</div>
        </el-card>

        <el-card v-if="isStudent" class="card">
          <template #header><span class="title">我的请假</span></template>
          <div class="stats">
            <div class="stat">
              <div class="num">{{ stats.pending }}</div>
              <div class="label">审批中</div>
            </div>
            <div class="stat">
              <div class="num">{{ stats.approved }}</div>
              <div class="label">已批准</div>
            </div>
            <div class="stat">
              <div class="num">{{ stats.completed }}</div>
              <div class="label">已销假</div>
            </div>
            <div class="stat-actions">
              <el-button @click="router.push('/my')">查看我的请假</el-button>
              <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
            </div>
          </div>

          <el-table v-if="recent.length" :data="recent" size="small" class="recent">
            <el-table-column prop="requestNo" label="单号" min-width="170" show-overflow-tooltip />
            <el-table-column prop="typeName" label="假别" width="90" />
            <el-table-column label="请假时段" min-width="200">
              <template #default="{ row }">{{ slotText(row) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
          <p v-else class="recent-empty">还没有请假记录，需要离校时点「新建请假」。</p>
        </el-card>

        <el-card v-if="!isStudent" class="card">
          <template #header>
            <div class="scope-head">
              <span class="title">{{ scopeTitle }}</span>
              <el-button v-if="canScopeBoard" size="small" text type="primary" @click="router.push('/scope-board')">查看班级名册</el-button>
            </div>
          </template>

          <div v-if="hasScope" class="scope">
            <div v-if="info.classes?.length" class="row">
              <span class="row-label">班级</span>
              <el-tag v-for="c in info.classes" :key="c.id" class="tag">{{ c.name }}</el-tag>
            </div>
            <div v-if="info.colleges?.length" class="row">
              <span class="row-label">学院</span>
              <el-tag v-for="c in info.colleges" :key="c.id" type="success" class="tag">{{ c.name }}</el-tag>
            </div>
            <div v-if="info.buildings?.length" class="row">
              <span class="row-label">楼栋</span>
              <el-tag v-for="b in info.buildings" :key="b" type="warning" class="tag">{{ b }}</el-tag>
            </div>
          </div>

          <el-table v-if="info.courses?.length" :data="info.courses" size="small" border class="courses">
            <el-table-column prop="name" label="课程" min-width="140" />
            <el-table-column label="上课时间" width="150">
              <template #default="{ row }">周{{ weekdays[row.weekday] }} 第{{ row.startPeriod }}-{{ row.endPeriod }}节</template>
            </el-table-column>
            <el-table-column prop="classroom" label="教室" width="110" />
            <el-table-column prop="className" label="班级" min-width="140" />
          </el-table>

          <el-empty v-if="!hasScope && !info.courses?.length" description="暂无职责范围，请联系管理员配置" :image-size="60" />
        </el-card>
      </section>

      <aside class="col-side">
        <el-card class="card">
          <template #header><span class="title">账号安全</span></template>
          <div class="security-row">
            <div>
              <div class="sec-title">登录密码</div>
              <div class="sec-desc">建议 8 位以上，含字母与数字</div>
            </div>
            <el-button @click="dialog = true">修改密码</el-button>
          </div>
        </el-card>

        <el-card v-if="quickLinks.length" class="card">
          <template #header><span class="title">快捷入口</span></template>
          <div class="links">
            <el-button v-for="l in quickLinks" :key="l.to" class="link-btn" @click="router.push(l.to)">
              {{ l.label }}
            </el-button>
          </div>
        </el-card>
      </aside>
    </div>
  </PageShell>

  <el-dialog v-model="dialog" :title="forced ? '首次登录：修改密码' : '修改密码'" width="420px"
             :show-close="!forced" :close-on-click-modal="false" :close-on-press-escape="!forced">
    <el-form label-width="90px">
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
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getProfile, changePassword } from '../api/profile'
import { myRequests } from '../api/leave'
import { useUserStore } from '../store/user'
import PageShell from '../components/PageShell.vue'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'
import { fmtMinute } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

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

/** 快捷入口按角色给，不再让用户自己找菜单。 */
const quickLinks = computed(() => {
  const links = []
  if (isStudent.value) {
    links.push({ label: '新建请假', to: '/apply' }, { label: '我的请假', to: '/my' })
  }
  if (roles.value.some((r) => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(r))) {
    links.push({ label: '审批待办', to: '/pending' })
  }
  if (roles.value.includes('COUNSELOR')) links.push({ label: '销假待办', to: '/check-in-pending' })
  if (roles.value.includes('TEACHER')) links.push({ label: '我的课程', to: '/teacher-schedule' })
  if (roles.value.includes('DORM')) links.push({ label: '查寝名单', to: '/dorm' })
  if (roles.value.includes('ATTENDANCE')) links.push({ label: '考勤查询', to: '/attendance' })
  if (roles.value.includes('MANAGER')) links.push({ label: '学院统计', to: '/manager-stats' })
  if (roles.value.includes('ADMIN')) links.push({ label: '管理后台', to: '/admin' })
  return links
})

const stats = reactive({ pending: 0, approved: 0, completed: 0 })
const recent = ref([])

/** 时段展示：有 periodSlot 用时段标签，否则回落到起止时间。 */
function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

async function load() {
  const res = await getProfile()
  info.value = res.data || {}
  if (isStudent.value) {
    try {
      const list = (await myRequests()).data?.items || []
      stats.pending = list.filter((r) => r.status === 'PENDING').length
      stats.approved = list.filter((r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)).length
      stats.completed = list.filter((r) => ['COMPLETED', 'ARCHIVED'].includes(r.status)).length
      recent.value = list.slice(0, 3)
    } catch (e) {
      // 统计失败不影响资料展示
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
.grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) 340px;
  gap: 16px;
  align-items: start;
}

.col-main { min-width: 0; }
.col-main > .card:last-child { margin-bottom: 0; }
.col-side > .card:last-child { margin-bottom: 0; }

.force-tip { margin-bottom: 12px; }
.card { margin-bottom: 16px; }

.head {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 18px;
  padding: 22px;
  border-radius: var(--app-radius);
  background: linear-gradient(135deg, #f5f8ff 0%, #eef3ff 100%);
}
.avatar { background: var(--app-primary); font-size: 26px; }
.who { flex: 1; min-width: 0; }
.name { font-size: 20px; font-weight: 600; color: var(--app-text); }
.role { margin-left: 8px; }
.sub { color: #6b7789; font-size: 13px; margin-top: 4px; }
.scope-line { color: var(--app-text-2); }
.staff-line { color: var(--app-text-2); font-size: 13px; }

.title { font-weight: 600; }
.stats { display: flex; align-items: center; gap: 40px; }
.stat { text-align: center; min-width: 72px; }
.num { font-size: 26px; font-weight: 600; color: var(--app-primary); }
.label { color: #6b7789; font-size: 13px; margin-top: 2px; }
.stat-actions { margin-left: auto; display: flex; gap: 8px; }

.security-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.sec-title { font-size: 14px; color: #303133; }
.sec-desc { font-size: 12px; color: #6b7789; margin-top: 4px; }

.links { display: flex; flex-wrap: wrap; gap: 8px; }
.link-btn { margin-left: 0; }

.row { display: flex; align-items: center; flex-wrap: wrap; margin-bottom: 10px; }
.row-label { width: 56px; color: #606266; font-size: 13px; flex: none; }
.tag { margin: 0 8px 4px 0; }
.courses { margin-top: 6px; }
.recent { margin-top: 16px; }
.recent-empty { margin: 14px 0 0; color: var(--app-text-3); font-size: 13px; }
.scope-head { display: flex; justify-content: space-between; align-items: center; }

@media (max-width: 1180px) {
  .grid { grid-template-columns: 1fr; }
  .col-side { order: 2; }
}
</style>
