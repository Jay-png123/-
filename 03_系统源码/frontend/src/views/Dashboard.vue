<template>
  <el-card>
    <h3 style="margin-top:0">{{ roleTitle }}</h3>
    <p class="hint">{{ roleHint }}</p>
    <el-space wrap>
      <el-button v-if="isStudent" type="primary" @click="router.push('/apply')">新建请假</el-button>
      <el-button v-if="isStudent" @click="router.push('/my')">我的请假</el-button>
      <el-button v-if="isApprover" type="primary" @click="router.push('/pending')">审批待办</el-button>
      <el-button v-if="isCounselor" @click="router.push('/check-in-pending')">销假待办</el-button>
    </el-space>
  </el-card>
  <el-card style="margin-top:16px">
    <el-descriptions :column="2" border>
      <el-descriptions-item label="账号">{{ user?.username }}</el-descriptions-item>
      <el-descriptions-item label="角色">{{ roleTitle }}</el-descriptions-item>
      <el-descriptions-item label="所属班级">
        {{ user?.classId ? '班级 ID ' + user.classId : '—' }}
      </el-descriptions-item>
      <el-descriptions-item label="数据范围">
        {{ scopeText }}
      </el-descriptions-item>
    </el-descriptions>
    <p class="hint" style="margin-bottom:0">
      演示数据均为虚构；系统按角色与数据范围返回可办理的申请，越权请求由服务端拒绝。
    </p>
  </el-card>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../store/user'

const store = useUserStore()
const router = useRouter()
const user = computed(() => store.user)

const labels = {
  STUDENT: '学生',
  COUNSELOR: '辅导员',
  COLLEGE_LEADER: '学院分管领导',
  DEAN: '院长',
  PARTY_COMMITTEE: '党政联席会',
  ADMIN: '系统管理员'
}
const roleTitle = computed(() => labels[store.role] || store.role)
const isStudent = computed(() => store.role === 'STUDENT')
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))

const hints = {
  STUDENT: '提交请假申请后可查看办理进度；请假开始前可以撤销。',
  COUNSELOR: '你只能审批自己所带班级的申请（≤3 天），并负责返校销假核验。',
  COLLEGE_LEADER: '你负责学院范围内 4–7 天请假的审批。',
  DEAN: '你负责学院范围内 8–14 天请假的审批。',
  PARTY_COMMITTEE: '你负责学院范围内 15–42 天请假的审批。',
  ADMIN: '你负责已销假申请的归档与系统维护，默认不参与审批。'
}
const roleHint = computed(() => hints[store.role] || '')
const scopeText = computed(() => {
  if (store.role === 'STUDENT' || store.role === 'COUNSELOR') return '班级范围'
  if (store.role === 'ADMIN') return '全部学院（仅归档与维护）'
  return '学院范围'
})
</script>

<style scoped>
.hint { color: #909399; font-size: 13px; }
</style>
