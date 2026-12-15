<template>
  <div class="page-enter">
    <PageHeader title="站内通知">
      <template #actions>
        <el-button :disabled="!unread" @click="onReadAll">
          <el-icon><Select /></el-icon>全部标为已读
        </el-button>
      </template>
    </PageHeader>

    <section class="panel">
      <div class="filterbar">
        <div class="segmented" role="tablist" aria-label="按已读状态筛选">
          <button
            v-for="tab in readTabs"
            :key="tab.value"
            type="button"
            role="tab"
            class="segmented__item"
            :class="{ 'is-active': readFilter === tab.value }"
            :aria-selected="readFilter === tab.value"
            @click="readFilter = tab.value"
          >
            {{ tab.label }}
            <span v-if="tab.value === 'UNREAD' && unread" class="seg-count">{{ unread }}</span>
          </button>
        </div>
        <el-select v-model="typeFilter" placeholder="全部类型" clearable style="width:150px">
          <el-option v-for="(label, val) in TYPE_LABELS" :key="val" :label="label" :value="val" />
        </el-select>
        <el-button v-if="typeFilter || readFilter !== 'ALL'" link @click="resetFilters">
          <el-icon><RefreshLeft /></el-icon>清除筛选
        </el-button>
        <div class="filterbar__spacer" />
        <span class="filterbar__count">共 <b>{{ total }}</b> 条</span>
      </div>

      <div v-loading="loading">
        <EmptyState v-if="!loading && error" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </EmptyState>
        <EmptyState
          v-else-if="!loading && !items.length"
          icon="Bell"
          :title="typeFilter || readFilter !== 'ALL' ? '没有符合条件的通知' : '暂无通知'"
          >
          <el-button v-if="typeFilter || readFilter !== 'ALL'" link type="primary" @click="resetFilters">清除筛选</el-button>
        </EmptyState>

        <div v-else class="rows">
          <article
            v-for="n in items"
            :key="n.id"
            class="row-item notice"
            :class="{ 'is-unread': !n.readAt, 'is-hoverable': hasRequest(n) || !n.readAt }"
            :role="hasRequest(n) || !n.readAt ? 'button' : undefined"
            :tabindex="hasRequest(n) || !n.readAt ? 0 : undefined"
            @click="onOpen(n)"
            @keydown.enter.prevent="onOpen(n)"
            @keydown.space.prevent="onOpen(n)"
          >
            <span class="unread-dot" :class="{ 'is-on': !n.readAt }" aria-hidden="true" />
            <div class="row-item__main">
              <div class="row-item__title">
                {{ n.title }}
                <span class="notice-type">{{ typeLabel(n.type) }}</span>
              </div>
              <div v-if="n.content" class="notice-content">{{ n.content }}</div>
            </div>
            <div class="row-item__side">
              <span class="notice-time">{{ fmtTime(n.createdAt) }}</span>
              <el-icon v-if="hasRequest(n)" class="row-item__go"><ArrowRight /></el-icon>
            </div>
          </article>
        </div>

        <el-pagination v-if="total > pageSize" layout="total, prev, pager, next"
                       :total="total" :page-size="pageSize" :current-page="page"
                       @current-change="onPage" />
      </div>
    </section>
  </div>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { useUserStore } from '../store/user'
import PageHeader from '../components/PageHeader.vue'
import EmptyState from '../components/EmptyState.vue'
import { useRouter } from 'vue-router'
import { listNotifications, markNotificationRead, markAllNotificationsRead } from '../api/notification'
import { fmtTime } from '../utils/format'

const router = useRouter()
const store = useUserStore()
const hasRequest = (n) => !!n.relatedId && n.relatedType === 'LEAVE_REQUEST' &&
  ['STUDENT', 'COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role)

/** 通知类型中文分组，与后端 noticeType 取值一一对应。 */
const TYPE_LABELS = {
  LEAVE_SUBMIT: '请假提交',
  LEAVE_RESUBMIT: '重新提交',
  LEAVE_APPROVE: '审批通过',
  LEAVE_REJECT: '审批驳回',
  LEAVE_RENEW_EXTEND: '续假批准',
  LEAVE_REVOKE: '申请撤销',
  LEAVE_ARCHIVE: '申请归档',
  LEAVE_AUTO_FINISH: '自动办结',
  CHECKIN_STUDENT_CONFIRMED: '返校确认',
  CHECKIN_COMPLETED: '销假完成',
  CHECKIN_FOLLOW_UP: '跟进提醒',
  CHECKIN_OVERDUE: '逾期提醒'
}
/** 未知消息类型统一显示中文兜底，不在面向学生的页面暴露原始码。 */
const typeLabel = (code) => TYPE_LABELS[code] || '系统通知'

const readTabs = [
  { value: 'ALL', label: '全部' },
  { value: 'UNREAD', label: '未读' },
  { value: 'READ', label: '已读' }
]

const items = ref([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const unread = ref(0)
const loading = ref(false)
const error = ref(false)
const typeFilter = ref('')
const readFilter = ref('ALL')

/** 清空全部本地筛选条件（纯前端过滤，无需重新拉取）。 */
function resetFilters() {
  typeFilter.value = ''
  readFilter.value = 'ALL'
}

let loadSeq = 0
watch([readFilter, typeFilter], () => {
  page.value = 1
  load()
})

async function load() {
  const seq = ++loadSeq
  loading.value = true
  error.value = false
  try {
    const res = await listNotifications({ page: page.value, pageSize: pageSize.value,
      readState: readFilter.value, type: typeFilter.value || undefined })
    if (seq !== loadSeq) return
    items.value = res.data?.items || []
    total.value = res.data?.total || 0
    unread.value = res.data?.unread || 0
    const lastPage = Math.max(1, Math.ceil(total.value / pageSize.value))
    if (page.value > lastPage) { page.value = lastPage; return load() }
  } catch (e) {
    if (seq === loadSeq) error.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

async function onOpen(n) {
  if (n.readAt && !hasRequest(n)) return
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
  if (hasRequest(n)) {
    const id = String(n.relatedId)
    if (store.role === 'STUDENT') return router.push({ path: '/my', query: { id } })
    if (store.role === 'COUNSELOR' && n.type?.startsWith('CHECKIN_')) {
      return router.push({ path: '/check-in-pending', query: { tab: n.type === 'CHECKIN_OVERDUE' ? 'overdue' : 'verify', id } })
    }
    if (['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role)) {
      return router.push({ path: '/pending', query: { id } })
    }
  }
  if (readFilter.value === 'UNREAD') await load()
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
.segmented { flex-wrap: wrap; }

.notice { align-items: flex-start; }
.notice.is-unread { background: #fffdfa; }
.notice.is-unread:hover { background: var(--bg-subtle); }

.unread-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: transparent;
  margin-top: 7px;
  flex: none;
}
.unread-dot.is-on { background: var(--brand-500); box-shadow: 0 0 0 3px var(--brand-50); }

.notice-type {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--ink-500);
  background: var(--bg-subtle);
  border-radius: 5px;
  padding: 1px 7px;
}
.notice-content {
  margin-top: 4px;
  font-size: 13.5px;
  color: var(--ink-600);
  line-height: 1.65;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.notice-time { font-size: 12.5px; color: var(--ink-400); white-space: nowrap; }

@media (max-width: 720px) {
  .notice-time { display: none; }
}
</style>
