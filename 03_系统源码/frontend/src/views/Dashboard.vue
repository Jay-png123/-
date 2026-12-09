<template>
  <el-card>
    <h3 class="hello">{{ user?.realName }}，你好</h3>
    <el-space wrap>
      <el-button v-if="isStudent" type="primary" @click="router.push('/apply')">新建请假</el-button>
      <el-button v-if="isStudent" @click="router.push('/my')">我的请假</el-button>
      <el-button v-if="isApprover" type="primary" @click="router.push('/pending')">审批待办</el-button>
      <el-button v-if="isCounselor" @click="router.push('/check-in-pending')">销假待办</el-button>
      <el-button v-if="isLecturer" type="primary" @click="router.push('/teacher-schedule')">我的课程</el-button>
      <el-button v-if="isDorm" type="primary" @click="router.push('/dorm')">查寝名单</el-button>
      <el-button @click="router.push('/profile')">个人中心</el-button>
    </el-space>
  </el-card>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '../store/user'

const store = useUserStore()
const router = useRouter()
const user = computed(() => store.user)

const isStudent = computed(() => store.role === 'STUDENT')
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isLecturer = computed(() => store.role === 'TEACHER')
const isDorm = computed(() => store.role === 'DORM')
</script>

<style scoped>
.hello { margin: 0 0 16px; font-weight: 600; }
</style>
