<template>
  <el-card>
    <div class="bar">
      <div>
        <h3 class="title">站内通知</h3>
        <span class="sub">只展示系统内消息，不发送短信/邮件</span>
      </div>
      <el-button :disabled="!unread" @click="onReadAll">全部标为已读</el-button>
    </div>

    <div class="filters">
      <el-select v-model="typeFilter" placeholder="全部类型" clearable style="width: 170px">
        <el-option v-for="(label, val) in TYPE_LABELS" :key="val" :label="label" :value="val" />
      </el-select>
      <el-select v-model="readFilter" style="width: 140px">
        <el-option label="全部状态" value="ALL" />
        <el-option label="未读" value="UNREAD" />
        <el-option label="已读" value="READ" />
      </el-select>
    </div>

    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="80">
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </el-empty>
    <el-empty v-else-if="!loading && !filteredItems.length" :description="items.length ? '当前条件下没有通知' : '暂无通知'" :image-size="80" />

    <div v-for="n in filteredItems" :key="n.id" class="notice" :class="{ unread: !n.readAt, clickable: n.relatedId }"
         role="button" tabindex="0" @click="onOpen(n)" @keydown.enter="onOpen(n)">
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
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listNotifications, markNotificationRead, markAllNotificationsRead } from '../api/notification'
import { fmtTime } from '../utils/format'

const router = useRouter()

/** 通知类型中文分组，与后端 noticeType 取值一一对应。 */
const TYPE_LABELS = {
  LEAVE_SUBMIT: '请假提交',
  LEAVE_RESUBMIT: '重新提交',
  LEAVE_APPROVE: '审批通过',
  LEAVE_RENEW_EXTEND: '续假批准',
  LEAVE_REVOKE: '申请撤销',
  LEAVE_ARCHIVE: '申请归档',
  CHECKIN_STUDENT_CONFIRMED: '返校确认',
  CHECKIN_COMPLETED: '销假完成',
  CHECKIN_FOLLOW_UP: '跟进提醒',
  CHECKIN_OVERDUE: '逾期提醒'
}

const items = ref([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const unread = ref(0)
const loading = ref(false)
const error = ref(false)
const typeFilter = ref('')
const readFilter = ref('ALL')

/** 本地按类型与已读状态过滤；后端分页仍以全量总数为准。 */
const filteredItems = computed(() => items.value.filter((n) => {
  if (typeFilter.value && n.type !== typeFilter.value) return false
  if (readFilter.value === 'UNREAD' && n.readAt) return false
  if (readFilter.value === 'READ' && !n.readAt) return false
  return true
}))

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await listNotifications({ page: page.value, pageSize: pageSize.value })
    items.value = res.data?.items || []
    total.value = res.data?.total || 0
    unread.value = res.data?.unread || 0
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

async function onOpen(n) {
  if (!n.readAt) {
    try {
      await markNotificationRead(n.id)
      n.readAt = fmtTime(new Date().toISOString())
      unread.value = Math.max(0, unread.value - 1)
      window.dispatchEvent(new Event('badge:refresh'))
    } catch (e) {
      // 标已读失败不阻断跳转
    }
  }
  // 有关联单据时跳到对应详情；无关联则留在本页。
  if (n.relatedId && /REQUEST/.test(n.relatedType || '')) {
    router.push({ path: '/my', query: { id: n.relatedId } })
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
.filters { display: flex; gap: 8px; margin-bottom: 16px; flex-wrap: wrap; }
.title { margin: 0; font-size: 18px; }
.sub { color: var(--app-text-3); font-size: 12px; }
.notice { padding: 12px 4px; border-bottom: 1px solid var(--app-border-light); }
.notice.clickable { cursor: pointer; }
.notice.clickable:hover { background: var(--app-bg-soft); }
.notice.unread { background: #f5f8ff; }
.notice-head { display: flex; align-items: center; gap: 8px; }
.notice-title { font-weight: 600; }
.notice-time { margin-left: auto; color: var(--app-text-3); font-size: 12px; }
.notice-content { margin-top: 6px; color: var(--app-text-2); font-size: 13px; line-height: 1.6; }
.pager { margin-top: 16px; justify-content: flex-end; }
</style>
