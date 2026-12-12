<template>
  <div class="handled">
    <div class="filterbar">
      <el-select v-model="typeFilter" placeholder="全部假别" clearable class="filter">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="classFilter" placeholder="全部班级" clearable class="filter is-wide">
        <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
      </el-select>
      <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                      range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                      class="date-filter" />
      <el-button v-if="typeFilter || classFilter || dateRange?.length" link @click="resetFilters">
        <el-icon><RefreshLeft /></el-icon>清除筛选
      </el-button>
      <div class="filterbar__spacer" />
      <span class="filterbar__count">共 <b>{{ filteredItems.length }}</b> 条</span>
    </div>

    <el-table :data="filteredItems" v-loading="loading" @row-dblclick="openDetail">
      <template #empty>
        <div v-if="error" class="ui-empty">
          <div class="ui-empty__icon"><el-icon><WarningFilled /></el-icon></div>
          <div class="ui-empty__title">列表加载失败</div>
          <p class="ui-empty__desc">网络或服务异常，请稍后重试。</p>
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </div>
        <EmptyState v-else icon="DocumentChecked" title="还没有已办记录"
                    desc="你审批或核验过的申请会在这里留档，便于追溯。" />
      </template>

      <el-table-column label="类型" width="94">
        <template #default="{ row }">
          <span class="kind" :class="row.kind === 'CHECKIN' ? 'is-checkin' : 'is-approve'">
            <i />{{ row.kind === 'CHECKIN' ? '销假核验' : '审批' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="单号" min-width="130">
        <template #default="{ row }"><RequestNo :value="row.requestNo" /></template>
      </el-table-column>
      <el-table-column label="学生" width="112">
        <template #default="{ row }">
          <div class="stu-name">{{ row.studentName }}</div>
          <div class="stu-no">{{ row.studentNo }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="className" label="班级" min-width="120" show-overflow-tooltip />
      <el-table-column prop="typeName" label="假别" width="70" />
      <el-table-column label="天数" width="76" align="right">
        <template #default="{ row }">{{ row.days == null ? '—' : `${row.days} 天` }}</template>
      </el-table-column>
      <el-table-column label="结果" width="88">
        <template #default="{ row }">
          <span class="result" :class="resultTone(row)">{{ resultLabel(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="comment" label="审批意见" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="row.comment ? '' : 'ui-meta'">{{ row.comment || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="处理时间" width="140">
        <template #default="{ row }"><span class="ui-meta tabular">{{ fmtTime(row.actedAt) }}</span></template>
      </el-table-column>
      <el-table-column label="申请状态" width="96">
        <template #default="{ row }"><StatusTag :status="row.status" size="small" /></template>
      </el-table-column>
      <el-table-column label="操作" width="88" align="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination v-if="data.total > data.pageSize" layout="total, prev, pager, next"
                   :total="data.total" :page-size="data.pageSize" :current-page="data.page"
                   @current-change="onPage" />

    <el-drawer v-model="drawer" title="申请详情" size="620px">
      <el-skeleton v-if="!detail" :rows="8" animated />
      <template v-else>
        <div class="ui-info-grid">
          <div class="ui-kv"><label>单号</label><div class="ui-code">{{ detail.requestNo }}</div></div>
          <div class="ui-kv"><label>学生</label><div>{{ detail.studentName }}（{{ detail.studentNo }}）</div></div>
          <div class="ui-kv"><label>班级</label><div>{{ detail.className }}</div></div>
          <div class="ui-kv"><label>假别</label><div>{{ detail.typeName }}</div></div>
          <div class="ui-kv span-2"><label>请假时间</label><div>{{ formatLeaveRange(detail) }}</div></div>
          <div class="ui-kv"><label>请假时长</label><div>{{ formatDays(detail) }}</div></div>
          <div class="ui-kv"><label>是否离校</label><div>{{ detail.offCampus === 'YES' ? '离校' : '不离校' }}</div></div>
          <div v-if="detail.offCampus === 'YES'" class="ui-kv span-2"><label>外出地点</label><div>{{ detail.destination || '—' }}</div></div>
        </div>

        <div class="handled-note">
          <div class="note-row"><span>本次办理</span><b>{{ resultLabel(currentRow) }}</b></div>
          <div class="note-row"><span>审批意见</span><span>{{ currentRow.comment || '—' }}</span></div>
          <div class="note-row"><span>处理时间</span><span>{{ fmtTime(currentRow.actedAt) }}</span></div>
        </div>

        <h4 class="drawer-title">审批流程</h4>
        <StepTimeline v-if="steps.length" :steps="steps" :current-round="detail.roundNo" />
        <p v-else class="empty-line">暂无流程记录</p>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { handledRequests, requestDetail, requestSteps } from '../api/leave'
import { fmtTime } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'
import RequestNo from '../components/RequestNo.vue'
import StatusTag from '../components/StatusTag.vue'
import EmptyState from '../components/EmptyState.vue'
import StepTimeline from '../components/StepTimeline.vue'

const loading = ref(false)
const error = ref(false)
const data = reactive({ items: [], page: 1, pageSize: 15, total: 0 })
const typeFilter = ref('')
const classFilter = ref('')
const dateRange = ref([])

const typeOptions = computed(() => [...new Set(data.items.map((r) => r.typeName).filter(Boolean))])
const classOptions = computed(() => [...new Set(data.items.map((r) => r.className).filter(Boolean))])

/** 纯前端本地筛选：假别、班级、处理日期范围。 */
const filteredItems = computed(() => data.items.filter((r) => {
  if (typeFilter.value && r.typeName !== typeFilter.value) return false
  if (classFilter.value && r.className !== classFilter.value) return false
  if (dateRange.value?.length === 2) {
    const day = (r.actedAt || '').slice(0, 10)
    if (day < dateRange.value[0] || day > dateRange.value[1]) return false
  }
  return true
}))

/** 清空全部本地筛选条件（纯前端过滤，无需重新拉取）。 */
function resetFilters() {
  typeFilter.value = ''
  classFilter.value = ''
  dateRange.value = []
}

const labels = {
  APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充',
  RETURNED: '已返校', NOT_RETURNED: '未返校',
  UNABLE_TO_VERIFY: '无法核实', DATE_DISCREPANCY: '日期不符'
}
const resultLabel = (row) => labels[row?.action] || row?.action || '—'
const resultTone = (row) => {
  if (row.kind === 'CHECKIN') return row.action === 'RETURNED' ? 'is-success' : 'is-warning'
  return row.action === 'APPROVE' ? 'is-success' : (row.action === 'REJECT' ? 'is-danger' : 'is-warning')
}

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await handledRequests({ page: data.page, pageSize: data.pageSize })
    Object.assign(data, res.data)
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

function onPage(p) {
  data.page = p
  load()
}

const drawer = ref(false)
const detail = ref(null)
const steps = ref([])
const currentRow = ref(null)

async function openDetail(row) {
  currentRow.value = row
  drawer.value = true
  detail.value = null
  steps.value = []
  try {
    const [d, s] = await Promise.all([requestDetail(row.id), requestSteps(row.id)])
    detail.value = d.data
    steps.value = s.data || []
  } catch (e) {
    detail.value = null
  }
}

onMounted(load)

// 供 ApprovalBoard 页头的“刷新”调用
defineExpose({ reload: load })
</script>

<style scoped>
.handled { display: flex; flex-direction: column; }
.filter { width: 140px; }
.filter.is-wide { width: 168px; }
.date-filter { width: 250px; }

.kind { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: var(--ink-600); }
.kind i { width: 6px; height: 6px; border-radius: 50%; background: var(--brand-500); }
.kind.is-checkin i { background: var(--success); }

.stu-name { font-size: 13px; font-weight: 600; color: var(--ink-800); line-height: 1.35; }
.stu-no { font-size: 11.5px; color: var(--ink-400); line-height: 1.35; }

.result { font-size: 12px; font-weight: 500; }
.result.is-success { color: var(--success); }
.result.is-danger { color: var(--danger); }
.result.is-warning { color: var(--warning); }

.handled-note { margin: 16px 0; display: flex; flex-direction: column; gap: 8px; }
.note-row { display: flex; gap: 12px; font-size: 13px; color: var(--ink-600); }
.note-row > span:first-child { width: 72px; flex: none; color: var(--ink-400); }
.drawer-title { margin: 20px 0 12px; font-size: 14px; color: var(--ink-800); }
.empty-line { font-size: 13px; color: var(--ink-400); }

@media (max-width: 900px) {
  .date-filter { width: 100%; }
  .total-text { display: none; }
}
</style>
