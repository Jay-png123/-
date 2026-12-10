<template>
  <el-card>
    <div class="bar">
      <div>
        <h3 class="title">站内通知</h3>
        <span class="sub">只展示系统内消息，不发送短信/邮件</span>
      </div>
      <el-button :disabled="!unread" @click="onReadAll">全部标为已读</el-button>
    </div>

    <el-empty v-if="!loading && !items.length" description="暂无通知" :image-size="80" />

    <div v-for="n in items" :key="n.id" class="notice" :class="{ unread: !n.readAt }" @click="onOpen(n)">
      <div class="notice-head">
        <span class="notice-title">{{ n.title }}</span>
        <el-tag v-if="!n.readAt" size="small" type="danger">未读</el-tag>
        <span class="notice-time">{{ fmtTime(n.createdAt) }}</span>
      </div>
      <div v-if="n.content" class="notice-content">{{ n.content }}</div>
    </div>

    <el-pagination v-if="total > pageSize" class="pager" layout="total, prev, pager, next"
                   :total="total" :page-size="pageSize" :current-page="page"
                   @current-change="onPage" />
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { listNotifications, markNotificationRead, markAllNotificationsRead } from '../api/notification'
import { fmtTime } from '../utils/format'

const items = ref([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const unread = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await listNotifications({ page: page.value, pageSize: pageSize.value })
    items.value = res.data?.items || []
    total.value = res.data?.total || 0
    unread.value = res.data?.unread || 0
  } finally {
    loading.value = false
  }
}

async function onOpen(n) {
  if (!n.readAt) {
    await markNotificationRead(n.id)
    await load()
    window.dispatchEvent(new Event('badge:refresh'))
  }
}

async function onReadAll() {
  await markAllNotificationsRead()
  await load()
  window.dispatchEvent(new Event('badge:refresh'))
}

function onPage(p) {
  page.value = p
  load()
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 16px; }
.title { margin: 0; font-size: 18px; }
.sub { color: var(--app-text-3); font-size: 12px; }
.notice { padding: 12px 4px; border-bottom: 1px solid var(--app-border-light); cursor: default; }
.notice.unread { background: #f5f8ff; }
.notice-head { display: flex; align-items: center; gap: 8px; }
.notice-title { font-weight: 600; }
.notice-time { margin-left: auto; color: var(--app-text-3); font-size: 12px; }
.notice-content { margin-top: 6px; color: var(--app-text-2); font-size: 13px; line-height: 1.6; }
.pager { margin-top: 16px; justify-content: flex-end; }
</style>
