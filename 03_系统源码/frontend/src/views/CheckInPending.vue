<template>
  <div class="page-enter">
    <PageHeader title="销假待办">
      <template #actions>
        <div class="segmented" role="tablist" aria-label="销假视图">
          <button
            type="button" role="tab" class="segmented__item"
            :class="{ 'is-active': tab === 'verify' }" :aria-selected="tab === 'verify'"
            @click="switchTab('verify')"
          >
            待核验
            <span v-if="total" class="seg-count">{{ total }}</span>
          </button>
          <button
            type="button" role="tab" class="segmented__item"
            :class="{ 'is-active': tab === 'overdue' }" :aria-selected="tab === 'overdue'"
            @click="switchTab('overdue')"
          >
            逾期待销假
            <span v-if="overdueTotal" class="seg-count is-danger">{{ overdueTotal }}</span>
          </button>
        </div>
      </template>
    </PageHeader>

    <section class="panel">
      <div class="filterbar">
        <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width:140px">
          <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="classFilter" placeholder="全部班级" clearable style="width:160px">
          <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
        </el-select>
        <el-button v-if="typeFilter || classFilter" link @click="resetFilters">
          <el-icon><RefreshLeft /></el-icon>清除筛选
        </el-button>
        <div class="filterbar__spacer" />
        <span class="filterbar__count">
          {{ tab === 'verify' ? '待核验' : '逾期待销假' }}
          <b>{{ tab === 'verify' ? total : overdueTotal }}</b> 条
        </span>
      </div>

      <Transition name="view-fade" mode="out-in">
        <!-- 待核验 -->
        <div v-if="tab === 'verify'" key="verify">
          <div class="compact-records" v-loading="loading">
            <article v-for="row in list" :key="row.requestId" class="compact-record">
              <div class="compact-record__line"><b>{{ row.studentName }}</b><el-tag :type="statusType(row.checkInStatus)">{{ statusLabel(row.checkInStatus) }}</el-tag></div>
              <p>{{ row.className }} · {{ row.leaveTypeName }}</p>
              <div class="compact-record__line"><span>确认于 {{ fmtTime(row.studentConfirmedAt) }}</span><el-button type="primary" plain @click="openRecord(row)">核验</el-button></div>
            </article>
            <EmptyState v-if="!loading && !list.length" :title="error ? '加载失败' : hasFilters ? '没有符合条件的记录' : '暂无待核验申请'">
              <el-button v-if="error" @click="load">重试</el-button>
              <el-button v-else-if="hasFilters" @click="resetFilters">清除筛选</el-button>
            </EmptyState>
          </div>
          <el-table class="wide-records" :data="list" v-loading="loading">
            <template #empty>
              <EmptyState v-if="error" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
                <el-button type="primary" plain @click="load">重新加载</el-button>
              </EmptyState>
              <EmptyState v-else-if="!loading" icon="CircleCheck" :title="hasFilters ? '没有符合条件的记录' : '暂无待核验申请'">
                <el-button v-if="hasFilters" @click="resetFilters">清除筛选</el-button>
              </EmptyState>
            </template>
            <el-table-column prop="requestNo" label="单号" width="190" show-overflow-tooltip />
            <el-table-column label="学生" width="140">
              <template #default="{ row }">
                <div class="stu-name">{{ row.studentName }}</div>
                <div class="stu-no">{{ row.studentNo }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="className" label="班级" width="140" />
            <el-table-column prop="leaveTypeName" label="假别" width="80" />
            <el-table-column label="请假结束" width="150">
              <template #default="{ row }"><span class="tabular">{{ fmtTime(row.leaveEndTime) }}</span></template>
            </el-table-column>
            <el-table-column label="学生确认时间" width="150">
              <template #default="{ row }"><span class="tabular">{{ fmtTime(row.studentConfirmedAt) }}</span></template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="statusType(row.checkInStatus)">{{ statusLabel(row.checkInStatus) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openRecord(row)">核验</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="total > pageSize" layout="total, prev, pager, next" :total="total"
                         :page-size="pageSize" :current-page="page" @current-change="onPageChange" />
        </div>

        <!-- 待销假（逾期） -->
        <div v-else key="overdue">
          <div class="compact-records" v-loading="loading2">
            <article v-for="row in overdueList" :key="row.requestId" class="compact-record">
              <div class="compact-record__line"><b>{{ row.studentName }}</b><el-tag type="warning">逾期 {{ row.overdueDays }} 天</el-tag></div>
              <p>{{ row.className }} · {{ row.leaveTypeName }}</p><p>请假结束 {{ fmtTime(row.leaveEndTime) }}</p>
              <div class="compact-record__actions"><el-button plain @click="openOnBehalf(row)">代登记</el-button><el-button type="primary" plain @click="openOverdue(row)">登记核实</el-button></div>
            </article>
            <EmptyState v-if="!loading2 && !overdueList.length" :title="error2 ? '加载失败' : hasFilters ? '没有符合条件的记录' : '暂无逾期待销假'">
              <el-button v-if="error2" @click="loadOverdue">重试</el-button>
              <el-button v-else-if="hasFilters" @click="resetFilters">清除筛选</el-button>
            </EmptyState>
          </div>
          <el-table class="wide-records" :data="overdueList" v-loading="loading2">
            <template #empty>
              <EmptyState v-if="error2" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
                <el-button type="primary" plain @click="loadOverdue">重新加载</el-button>
              </EmptyState>
              <EmptyState v-else-if="!loading2" icon="Sunny" :title="hasFilters ? '没有符合条件的记录' : '暂无逾期待销假'">
                <el-button v-if="hasFilters" @click="resetFilters">清除筛选</el-button>
              </EmptyState>
            </template>
            <el-table-column prop="requestNo" label="单号" width="190" show-overflow-tooltip />
            <el-table-column label="学生" width="140">
              <template #default="{ row }">
                <div class="stu-name">{{ row.studentName }}</div>
                <div class="stu-no">{{ row.studentNo }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="className" label="班级" width="140" />
            <el-table-column prop="leaveTypeName" label="假别" width="80" />
            <el-table-column label="应返校时间" width="150">
              <template #default="{ row }"><span class="tabular">{{ fmtTime(row.leaveEndTime) }}</span></template>
            </el-table-column>
            <el-table-column label="逾期" width="110">
              <template #default="{ row }">
                <el-tag :type="row.overdueDays > 3 ? 'danger' : 'warning'">已逾期 {{ row.overdueDays }} 天</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="170" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openOverdue(row)">登记核实</el-button>
                <el-button link type="primary" @click="openOnBehalf(row)">代登记</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="overdueTotal > overduePageSize" layout="total, prev, pager, next" :total="overdueTotal"
                         :page-size="overduePageSize" :current-page="overduePage" @current-change="onOverduePage" />
        </div>
      </Transition>
    </section>

    <el-dialog v-model="dialog" :title="mode === 'history' ? '销假详情' : mode === 'overdue' ? '逾期核实登记' : '销假核验'" width="660px"
               :close-on-click-modal="!verifying" :close-on-press-escape="!verifying" :show-close="!verifying" @close="onDetailClosed">
      <template v-if="current">
        <div class="ui-info-grid">
          <div class="ui-kv"><label>单号</label><div class="ui-code">{{ current.requestNo }}</div></div>
          <div class="ui-kv"><label>学生</label><div>{{ current.studentName }}（{{ current.studentNo }}）</div></div>
          <div class="ui-kv"><label>班级</label><div>{{ current.className }}</div></div>
          <div class="ui-kv"><label>假别</label><div>{{ current.leaveTypeName }}</div></div>
          <div class="ui-kv"><label>请假开始</label><div>{{ fmtTime(current.leaveStartTime) }}</div></div>
          <div class="ui-kv"><label>请假结束</label><div>{{ fmtTime(current.leaveEndTime) }}</div></div>
          <div class="ui-kv"><label>申报返校</label><div>{{ fmtTime(current.studentReportedReturnTime) }}</div></div>
          <div class="ui-kv"><label>学生确认</label><div>{{ fmtTime(current.studentConfirmedAt) }}</div></div>
        </div>

        <div class="dialog-section">
          <h4 class="dialog-section__title">处理记录</h4>
          <el-skeleton v-if="eventsLoading" :rows="2" animated />
          <el-button v-else-if="eventsError" link type="primary" @click="loadEvents(current.requestId)">记录加载失败，重试</el-button>
          <div v-else-if="events.length">
            <article v-for="event in events" :key="event.id" class="compact-record">
              <div class="compact-record__line"><b>{{ eventTypeLabel(event.eventType) }}</b><span>{{ fmtTime(event.occurredAt) }}</span></div>
              <p v-if="event.result || event.reportedReturnTime">{{ resultLabels[event.result] || event.result || '' }}<span v-if="event.reportedReturnTime"> · 返校 {{ fmtTime(event.reportedReturnTime) }}</span></p>
              <p v-if="event.note" class="event-note">{{ event.note }}</p>
            </article>
          </div>
          <p v-else class="ui-meta">暂无处理记录</p>
        </div>

        <p v-if="mode === 'history'" class="ui-meta">{{ current.checkInStatus ? statusLabel(current.checkInStatus) : '当前无需办理销假' }}</p>
        <div v-else class="dialog-section">
          <h4 class="dialog-section__title">核验结果</h4>
          <el-form label-position="top" :disabled="verifying">
            <el-form-item label="结果" required>
              <el-select v-model="form.result" placeholder="请选择核验结果" style="width: 100%">
                <el-option label="已返校" value="RETURNED" />
                <el-option label="未返校" value="NOT_RETURNED" />
                <el-option label="无法核实" value="UNABLE_TO_VERIFY" />
                <el-option label="日期不一致" value="DATE_DISCREPANCY" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="form.result === 'RETURNED'" label="核实返校时间" required>
              <el-date-picker v-model="form.verifiedReturnTime" type="datetime"
                              value-format="YYYY-MM-DDTHH:mm:ss" placeholder="选择核实返校时间" style="width: 100%" />
            </el-form-item>
            <el-form-item label="核验说明">
              <el-input v-model="form.note" type="textarea" :rows="3" maxlength="500" placeholder="选填" />
            </el-form-item>
          </el-form>
        </div>
      </template>
      <EmptyState v-else-if="detailError" icon="WarningFilled" title="详情加载失败" :desc="detailError">
        <el-button @click="openById(route.query.id, tab)">重试</el-button>
      </EmptyState>
      <el-skeleton v-else :rows="5" animated />
      <template #footer>
        <el-button :disabled="verifying" @click="dialog = false">{{ mode === 'history' || !current ? '关闭' : '取消' }}</el-button>
        <el-button v-if="current && mode !== 'history'" type="primary" :loading="verifying" @click="onVerify">{{ mode === 'overdue' ? '提交登记' : '提交核验' }}</el-button>
      </template>
    </el-dialog>

    <!-- 学生不便自行销假时，由辅导员/管理员代登记实际返校时间（一步完成销假） -->
    <el-dialog v-model="onBehalfDialog" title="教师代登记返校" width="520px"
               :close-on-click-modal="!onBehalfSubmitting" :close-on-press-escape="!onBehalfSubmitting" :show-close="!onBehalfSubmitting">
      <div v-if="onBehalfRow" class="ui-info-grid">
        <div class="ui-kv"><label>单号</label><div class="ui-code">{{ onBehalfRow.requestNo }}</div></div>
        <div class="ui-kv"><label>学生</label><div>{{ onBehalfRow.studentName }}（{{ onBehalfRow.studentNo }}）</div></div>
        <div class="ui-kv"><label>班级</label><div>{{ onBehalfRow.className }}</div></div>
        <div class="ui-kv"><label>应返校</label><div>{{ fmtTime(onBehalfRow.leaveEndTime) }}</div></div>
      </div>
      <div class="dialog-section">
        <el-form label-position="top" :disabled="onBehalfSubmitting">
          <el-form-item label="实际返校时间" required>
            <el-date-picker v-model="onBehalfForm.actualReturnTime" type="datetime"
                            value-format="YYYY-MM-DDTHH:mm:ss" placeholder="选择实际返校时间" style="width: 100%" />
          </el-form-item>
          <el-form-item label="登记说明">
            <el-input v-model="onBehalfForm.note" type="textarea" :rows="3" maxlength="500"
                      placeholder="例如：学生因病未能自行操作，已当面核实的返校时间" />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button :disabled="onBehalfSubmitting" @click="onBehalfDialog = false">取消</el-button>
        <el-button type="primary" :loading="onBehalfSubmitting" @click="submitOnBehalf">确认代登记</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PageHeader from '../components/PageHeader.vue'
import EmptyState from '../components/EmptyState.vue'
import { ElMessage } from 'element-plus'
import { checkInPending, checkInProgress, verifyCheckInRequest, checkInOverdue,
  checkInOnBehalf, overdueReviewRequest, requestDetail, listTypes } from '../api/leave'
import { scopeClasses } from '../api/scope'
import { fmtTime } from '../utils/format'
import { checkInStatusLabel as statusLabel, checkInStatusType as statusType } from '../utils/leaveStatus'

const route = useRoute()
const router = useRouter()
const tab = computed(() => route.query.tab === 'overdue' ? 'overdue' : 'verify')
const typeFilter = ref('')
const classFilter = ref('')
const typeOptions = ref([])
const classOptions = ref([])
const hasFilters = computed(() => !!(typeFilter.value || classFilter.value))

function resetFilters() {
  typeFilter.value = ''
  classFilter.value = ''
}
const list = ref([])
const events = ref([])
const loading = ref(false)
const loading2 = ref(false)
const error = ref(false)
const error2 = ref(false)
const verifying = ref(false)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const overdueList = ref([])
const overduePage = ref(1)
const overduePageSize = ref(20)
const overdueTotal = ref(0)
const dialog = ref(false)
const current = ref(null)
const mode = ref('verify')
const onBehalfDialog = ref(false)
const onBehalfRow = ref(null)
const onBehalfForm = ref({ actualReturnTime: null, note: '' })
const onBehalfSubmitting = ref(false)

const eventTypeMap = {
  STUDENT_CONFIRMED: '学生确认返校',
  COUNSELOR_VERIFIED: '辅导员核验',
  COUNSELOR_ON_BEHALF: '教师代登记',
  FOLLOW_UP_RECORDED: '跟进记录',
  RETURN_COMPLETED: '销假完成'
}
const eventTypeLabel = (t) => eventTypeMap[t] || t

const form = ref({ result: '', verifiedReturnTime: null, note: '' })

const versions = { verify: 0, overdue: 0 }
const configs = {
  verify: { list, page, size: pageSize, total, loading, error, fetch: checkInPending },
  overdue: { list: overdueList, page: overduePage, size: overduePageSize, total: overdueTotal, loading: loading2, error: error2, fetch: checkInOverdue }
}
async function loadList(name) {
  const cfg = configs[name]
  const seq = ++versions[name]
  cfg.loading.value = true
  cfg.error.value = false
  try {
    const res = await cfg.fetch({ page: cfg.page.value, pageSize: cfg.size.value,
      typeName: typeFilter.value || undefined, className: classFilter.value || undefined })
    if (seq !== versions[name]) return
    cfg.list.value = res.data?.items || []
    cfg.total.value = res.data?.total || 0
    const last = Math.max(1, Math.ceil(cfg.total.value / cfg.size.value))
    if (cfg.page.value > last) { cfg.page.value = last; return loadList(name) }
  } catch {
    if (seq === versions[name]) { cfg.list.value = []; cfg.error.value = true }
  } finally {
    if (seq === versions[name]) cfg.loading.value = false
  }
}
const load = () => loadList('verify')
const loadOverdue = () => loadList('overdue')
function refreshLists() { load(); loadOverdue() }
watch([typeFilter, classFilter], () => {
  page.value = 1
  overduePage.value = 1
  refreshLists()
})

function switchTab(name) {
  if (tab.value === name) return
  router.replace({ query: name === 'overdue' ? { tab: name } : {} })
}

function onPageChange(p) {
  page.value = p
  load()
}

function onOverduePage(p) {
  overduePage.value = p
  loadOverdue()
}

let detailSeq = 0
const detailError = ref('')
const eventsError = ref(false)
const eventsLoading = ref(false)
const resultLabels = { RETURNED: '已返校', NOT_RETURNED: '未返校', UNABLE_TO_VERIFY: '无法核实', DATE_DISCREPANCY: '日期不一致' }

function startDetail(name, row = null) {
  ++detailSeq
  mode.value = name
  current.value = row
  events.value = []
  eventsError.value = false
  eventsLoading.value = false
  detailError.value = ''
  form.value = { result: '', verifiedReturnTime: null, note: '' }
  dialog.value = true
  return detailSeq
}
async function loadEvents(id, seq = detailSeq) {
  eventsLoading.value = true
  eventsError.value = false
  try {
    const res = await checkInProgress(id)
    if (seq === detailSeq) events.value = res.data?.events || []
  } catch {
    if (seq === detailSeq) eventsError.value = true
  } finally {
    if (seq === detailSeq) eventsLoading.value = false
  }
}
function openRecord(row) { loadEvents(row.requestId, startDetail('verify', row)) }
function openOverdue(row) { loadEvents(row.requestId, startDetail('overdue', row)) }

async function openById(id, name) {
  const seq = startDetail(name)
  try {
    let actual = name
    let row = (await configs[name].fetch({ page: 1, pageSize: 1, requestId: id })).data?.items?.[0]
    if (seq !== detailSeq) return
    if (!row) {
      actual = name === 'overdue' ? 'verify' : 'overdue'
      row = (await configs[actual].fetch({ page: 1, pageSize: 1, requestId: id })).data?.items?.[0]
      if (seq !== detailSeq) return
    }
    if (row) {
      current.value = row
      mode.value = actual
      loadEvents(id, seq)
      return
    }
    const [d, p] = await Promise.all([requestDetail(id), checkInProgress(id)])
    if (seq !== detailSeq) return
    current.value = { ...d.data, requestId: id, leaveTypeName: d.data.typeName,
      leaveStartTime: d.data.startTime, leaveEndTime: d.data.endTime,
      studentReportedReturnTime: p.data?.studentReportedReturnTime, studentConfirmedAt: p.data?.studentConfirmedAt,
      checkInStatus: p.data?.status }
    events.value = p.data?.events || []
    mode.value = 'history'
  } catch (e) {
    if (seq === detailSeq) detailError.value = e.response?.data?.message || e.message || '无法读取销假详情'
  }
}
function onDetailClosed() {
  ++detailSeq
  if (route.path !== '/check-in-pending' || !route.query.id) return
  const { id, ...query } = route.query
  router.replace({ query })
}
watch(() => [route.path, route.query.id, tab.value], ([path, id, name]) => {
  if (path !== '/check-in-pending') return
  if (typeof id === 'string' && /^[1-9]\d*$/.test(id)) openById(id, name)
  else dialog.value = false
}, { immediate: true })

function openOnBehalf(row) {
  onBehalfRow.value = row
  onBehalfForm.value = { actualReturnTime: null, note: '' }
  onBehalfDialog.value = true
}

async function submitOnBehalf() {
  if (onBehalfSubmitting.value || !onBehalfRow.value) return
  if (!onBehalfForm.value.actualReturnTime) {
    ElMessage.warning('请选择实际返校时间')
    return
  }
  onBehalfSubmitting.value = true
  try {
    await checkInOnBehalf(onBehalfRow.value.requestId, onBehalfForm.value)
    ElMessage.success('已代登记返校，销假完成')
    onBehalfDialog.value = false
    load()
    loadOverdue()
    window.dispatchEvent(new Event('badge:refresh'))
  } catch {
    // 请求层已提示失败，保留输入。
  } finally {
    onBehalfSubmitting.value = false
  }
}

async function onVerify() {
  if (verifying.value || !current.value || mode.value === 'history') return
  const { result, verifiedReturnTime, note } = form.value
  if (!result) { ElMessage.warning('请选择核验结果'); return }
  if (result === 'RETURNED' && !verifiedReturnTime) { ElMessage.warning('请选择核实返校时间'); return }
  const id = current.value.requestId
  const name = mode.value
  const seq = detailSeq
  const submit = name === 'overdue' ? overdueReviewRequest : verifyCheckInRequest
  verifying.value = true
  try {
    const res = await submit(id, { result, verifiedReturnTime: result === 'RETURNED' ? verifiedReturnTime : null, note })
    const status = res.data?.status
    ElMessage.success(status === 'COMPLETED' ? '销假已完成' : status === 'FOLLOW_UP' ? '已登记，仍需跟进' : '核验已登记')
    if (seq === detailSeq) openById(id, name)
    refreshLists()
    window.dispatchEvent(new Event('badge:refresh'))
  } catch (e) {
    if ([403, 409].includes(e.response?.status)) {
      if (seq === detailSeq) openById(id, name)
      refreshLists()
      window.dispatchEvent(new Event('badge:refresh'))
    }
  } finally {
    verifying.value = false
  }
}

onMounted(async () => {
  refreshLists()
  const [types, classes] = await Promise.allSettled([listTypes(), scopeClasses()])
  typeOptions.value = (types.value?.data || []).map((r) => r.name).filter(Boolean)
  classOptions.value = [...new Set((classes.value?.data?.items || []).map((r) => r.name).filter(Boolean))]
})
</script>

<style scoped>
.stu-name { font-size: 14.5px; font-weight: 600; color: var(--ink-800); line-height: 1.35; }
.stu-no { font-size: 12.5px; color: var(--ink-400); line-height: 1.35; }
.seg-count.is-danger { background: var(--danger-soft); color: var(--danger); }

.dialog-section { margin-top: 20px; }
.event-note { overflow-wrap: anywhere; white-space: pre-wrap; }
@media (max-width: 760px) {
  .filterbar .el-select { flex: 1 1 125px; min-width: 0; }
  .filterbar__spacer { display: none; }
}
.dialog-section__title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 650;
  color: var(--ink-900);
}
</style>
