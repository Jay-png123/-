<template>
  <div class="wrap">
    <el-alert v-if="forced" type="warning" :closable="false" show-icon class="force-tip"
              title="首次登录需要修改密码" description="修改成功后才能使用其他功能。" />

    <el-card class="card">
      <div class="head">
        <el-avatar :size="64" class="avatar">{{ initial }}</el-avatar>
        <div class="who">
          <div class="name">
            {{ info.realName }}
            <el-tag v-for="(r, i) in info.roleNames" :key="i" size="small" class="role">{{ r }}</el-tag>
          </div>
          <div class="sub">{{ idLabel }} {{ idValue }}</div>
        </div>
      </div>

      <el-descriptions :column="2" border class="detail">
        <el-descriptions-item v-if="isStudent" label="学院">{{ info.collegeName || '未分配学院' }}</el-descriptions-item>
        <el-descriptions-item v-if="isStudent" label="年级">{{ info.grade ? info.grade + ' 级' : '—' }}</el-descriptions-item>
        <el-descriptions-item v-if="isStudent" label="班级" :span="2">{{ info.className || '未分配班级' }}</el-descriptions-item>
        <el-descriptions-item v-if="!isStudent && info.phone" label="联系电话" :span="2">{{ info.phone }}</el-descriptions-item>
      </el-descriptions>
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
    </el-card>

    <el-card class="card">
      <template #header><span class="title">账号安全</span></template>
      <div class="security-row">
        <div>
          <div class="sec-title">登录密码</div>
          <div class="sec-desc">建议使用 8 位以上、包含字母与数字的密码</div>
        </div>
        <el-button @click="dialog = true">修改密码</el-button>
      </div>
    </el-card>

    <el-card v-if="!isStudent" class="card">
      <template #header>
        <div class="scope-head">
          <span class="title">经办范围</span>
          <el-button v-if="canScopeBoard" size="small" text type="primary" @click="router.push('/scope-board')">查看班级名册</el-button>
        </div>
      </template>

      <div v-if="hasScope" class="scope">
        <div v-if="info.classes?.length" class="row">
          <span class="label">班级</span>
          <el-tag v-for="c in info.classes" :key="c.id" class="tag">{{ c.name }}</el-tag>
        </div>
        <div v-if="info.colleges?.length" class="row">
          <span class="label">学院</span>
          <el-tag v-for="c in info.colleges" :key="c.id" type="success" class="tag">{{ c.name }}</el-tag>
        </div>
        <div v-if="info.buildings?.length" class="row">
          <span class="label">楼栋</span>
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

      <el-empty v-if="!hasScope && !info.courses?.length" description="暂无经办范围" :image-size="60" />
    </el-card>
  </div>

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

const stats = reactive({ pending: 0, approved: 0, completed: 0 })

async function load() {
  const res = await getProfile()
  info.value = res.data || {}
  if (isStudent.value) {
    try {
      const list = (await myRequests()).data?.items || []
      stats.pending = list.filter((r) => r.status === 'PENDING').length
      stats.approved = list.filter((r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)).length
      stats.completed = list.filter((r) => ['COMPLETED', 'ARCHIVED'].includes(r.status)).length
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
.wrap { max-width: none; }
.force-tip { margin-bottom: 12px; }
.card { margin-bottom: 16px; }
.head { display: flex; align-items: center; gap: 16px; margin-bottom: 16px; padding: 20px; border-radius: var(--app-radius); background: linear-gradient(135deg, #f5f8ff 0%, #eef3ff 100%); }
.avatar { background: var(--app-primary); font-size: 24px; }
.who { flex: 1; }
.name { font-size: 20px; font-weight: 600; color: var(--app-text); }
.role { margin-left: 8px; }
.sub { color: #6b7789; font-size: 13px; margin-top: 4px; }
.title { font-weight: 600; }
.stats { display: flex; align-items: center; gap: 40px; }
.stat { text-align: center; min-width: 72px; }
.num { font-size: 26px; font-weight: 600; color: var(--app-primary); }
.label { color: #6b7789; font-size: 13px; margin-top: 2px; }
.stat-actions { margin-left: auto; display: flex; gap: 8px; }
.security-row { display: flex; align-items: center; justify-content: space-between; }
.sec-title { font-size: 14px; color: #303133; }
.sec-desc { font-size: 12px; color: #6b7789; margin-top: 4px; }
.row { display: flex; align-items: center; margin-bottom: 10px; }
.row .label { width: 56px; color: #606266; font-size: 13px; }
.tag { margin-right: 8px; }
.courses { margin-top: 6px; }
.scope-head { display: flex; justify-content: space-between; align-items: center; }
</style>
