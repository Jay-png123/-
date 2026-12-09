<template>
  <div class="wrap">
    <el-alert v-if="forced" type="warning" :closable="false" show-icon class="force-tip"
              title="首次登录需要修改密码" description="修改成功后才能使用其他功能。" />

    <el-card>
      <div class="head">
        <el-avatar :size="54" class="avatar">{{ initial }}</el-avatar>
        <div class="who">
          <div class="name">
            {{ info.realName }}
            <el-tag v-for="(r, i) in info.roleNames" :key="i" size="small" class="role">{{ r }}</el-tag>
          </div>
          <div class="meta">
            <template v-if="info.studentNo">
              <span>学号 {{ info.studentNo }}</span>
              <span v-if="info.username !== info.studentNo" class="dot">·</span>
              <span v-if="info.username !== info.studentNo">账号 {{ info.username }}</span>
            </template>
            <span v-else>账号 {{ info.username }}</span>
          </div>
        </div>
        <el-button type="primary" @click="dialog = true">修改密码</el-button>
      </div>
    </el-card>

    <el-card class="section">
      <template #header><span class="title">我的范围</span></template>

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

      <el-empty v-if="!hasScope && !info.courses?.length" description="暂无数据范围" :image-size="60" />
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
const hasScope = computed(() =>
  !!(info.value.classes?.length || info.value.colleges?.length || info.value.buildings?.length))

async function load() {
  const res = await getProfile()
  info.value = res.data || {}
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
  await load()
  if (forced.value) dialog.value = true
})
</script>

<style scoped>
.wrap { max-width: 1080px; }
.force-tip { margin-bottom: 12px; }
.head { display: flex; align-items: center; gap: 16px; }
.avatar { background: #409eff; font-size: 22px; }
.who { flex: 1; }
.name { font-size: 18px; font-weight: 600; }
.role { margin-left: 8px; }
.meta { color: #909399; font-size: 13px; margin-top: 4px; }
.dot { margin: 0 6px; }
.section { margin-top: 16px; }
.title { font-weight: 600; }
.row { display: flex; align-items: center; margin-bottom: 10px; }
.label { width: 56px; color: #606266; font-size: 13px; }
.tag { margin-right: 8px; }
.courses { margin-top: 6px; }
</style>
