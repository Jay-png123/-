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
            待销假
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
          {{ tab === 'verify' ? '待核验' : '待销假' }}
          <b>{{ tab === 'verify' ? filteredList.length : filteredOverdue.length }}</b> 条
        </span>
      </div>

      <Transition name="view-fade" mode="out-in">
        <!-- 待核验 -->
        <div v-if="tab === 'verify'" key="verify">
          <el-table :data="filteredList" v-loading="loading">
            <template #empty>
              <EmptyState v-if="error" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
                <el-button type="primary" plain @click="load">重新加载</el-button>
              </EmptyState>
              <EmptyState v-else icon="CircleCheck" title="暂无待核验申请" desc="学生确认返校后会出现在这里。" />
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
          <el-pagination v-if="total > 0" layout="total, prev, pager, next" :total="total"
                         :page-size="pageSize" :current-page="page" @current-change="onPageChange" />
        </div>

        <!-- 待销假（逾期） -->
        <div v-else key="overdue">
          <el-table :data="filteredOverdue" v-loading="loading2">
            <template #empty>
              <EmptyState v-if="error2" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
                <el-button type="primary" plain @click="loadOverdue">重新加载</el-button>
              </EmptyState>
              <EmptyState v-else icon="Sunny" title="暂无逾期未销假申请" desc="所有已结束的假期都已完成销假。" />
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
            <el-table-column label="说明" min-width="180">
              <template #default>
                <span class="ui-meta">学生尚未确认返校，请提醒本人办理销假</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="170" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openOverdue(row)">登记核实</el-button>
                <el-button link type="primary" @click="openOnBehalf(row)">代登记</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="overdueTotal > 0" layout="total, prev, pager, next" :total="overdueTotal"
                         :page-size="overduePageSize" :current-page="overduePage" @current-change="onOverduePage" />
        </div>
      </Transition>
    </section>

    <el-dialog v-model="dialog" :title="mode === 'overdue' ? '逾期核实登记' : '销假核验'" width="660px">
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
          <el-table :data="events" size="small">
            <el-table-column label="事件" width="130">
              <template #default="{ row }">{{ eventTypeLabel(row.eventType) }}</template>
            </el-table-column>
            <el-table-column prop="result" label="结果" width="120" />
            <el-table-column label="返校时间" width="150">
              <template #default="{ row }">{{ fmtTime(row.reportedReturnTime) }}</template>
            </el-table-column>
            <el-table-column prop="note" label="说明" min-width="120" show-overflow-tooltip />
            <el-table-column label="发生时间" width="150">
              <template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template>
            </el-table-column>
          </el-table>
        </div>

        <div class="dialog-section">
          <h4 class="dialog-section__title">核验结果</h4>
          <el-form label-position="top">
            <el-form-item label="结果">
              <el-select v-model="form.result" placeholder="请选择核验结果" style="width: 100%">
                <el-option label="已返校" value="RETURNED" />
                <el-option label="未返校" value="NOT_RETURNED" />
                <el-option label="无法核实" value="UNABLE_TO_VERIFY" />
                <el-option label="日期不一致" value="DATE_DISCREPANCY" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="form.result === 'RETURNED'" label="核实返校时间">
              <el-date-picker v-model="form.verifiedReturnTime" type="datetime"
                              value-format="YYYY-MM-DDTHH:mm:ss" placeholder="选择核实返校时间" style="width: 100%" />
            </el-form-item>
            <el-form-item label="核验说明">
              <el-input v-model="form.note" type="textarea" :rows="3" maxlength="500" placeholder="选填" />
            </el-form-item>
          </el-form>
        </div>
      </template>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="verifying" :disabled="verifying" @click="onVerify">提交核验</el-button>
      </template>
    </el-dialog>

    <!-- 学生不便自行销假时，由辅导员/管理员代登记实际返校时间（一步完成销假） -->
    <el-dialog v-model="onBehalfDialog" title="教师代登记返校" width="520px">
      <div v-if="onBehalfRow" class="ui-info-grid">
        <div class="ui-kv"><label>单号</label><div class="ui-code">{{ onBehalfRow.requestNo }}</div></div>
        <div class="ui-kv"><label>学生</label><div>{{ onBehalfRow.studentName }}（{{ onBehalfRow.studentNo }}）</div></div>
        <div class="ui-kv"><label>班级</label><div>{{ onBehalfRow.className }}</div></div>
        <div class="ui-kv"><label>应返校</label><div>{{ fmtTime(onBehalfRow.leaveEndTime) }}</div></div>
      </div>
      <div class="dialog-section">
        <el-form label-position="top">
          <el-form-item label="实际返校时间">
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
        <el-button @click="onBehalfDialog = false">取消</el-button>
        <el-button type="primary" :loading="onBehalfSubmitting" @click="submitOnBehalf">确认代登记</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import EmptyState from '../components/EmptyState.vue'
import { ElMessage } from 'element-plus'
import { checkInPending, checkInProgress, verifyCheckInRequest, checkInOverdue,
  checkInOnBehalf, overdueReviewRequest } from '../api/leave'
import { fmtTime } from '../utils/format'
import { checkInStatusLabel as statusLabel, checkInStatusType as statusType } from '../utils/leaveStatus'

const tab = ref('verify')
const typeFilter = ref('')
const classFilter = ref('')

/** 清空全部本地筛选条件（纯前端过滤，无需重新拉取）。 */
function resetFilters() {
  typeFilter.value = ''
  classFilter.value = ''
}

const typeOptions = computed(() => [
  ...new Set([...list.value, ...overdueList.value].map((r) => r.leaveTypeName).filter(Boolean))
])
const classOptions = computed(() => [
  ...new Set([...list.value, ...overdueList.value].map((r) => r.className).filter(Boolean))
])

/** 纯前端本地筛选：假别、班级，分别作用于待核验与逾期两个列表。 */
const filteredList = computed(() => list.value.filter((r) =>
  (!typeFilter.value || r.leaveTypeName === typeFilter.value)
  && (!classFilter.value || r.className === classFilter.value)))
const filteredOverdue = computed(() => overdueList.value.filter((r) =>
  (!typeFilter.value || r.leaveTypeName === typeFilter.value)
  && (!classFilter.value || r.className === classFilter.value)))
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

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await checkInPending({ page: page.value, pageSize: pageSize.value })
    list.value = res.data?.items || []
    total.value = res.data?.total || 0
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

async function loadOverdue() {
  loading2.value = true
  error2.value = false
  try {
    const res = await checkInOverdue({ page: overduePage.value, pageSize: overduePageSize.value })
    overdueList.value = res.data?.items || []
    overdueTotal.value = res.data?.total || 0
  } catch (e) {
    error2.value = true
  } finally {
    loading2.value = false
  }
}

function onTab(name) {
  if (name === 'overdue') loadOverdue()
}

function switchTab(name) {
  if (tab.value === name) return
  tab.value = name
  onTab(name)
}

function onPageChange(p) {
  page.value = p
  load()
}

function onOverduePage(p) {
  overduePage.value = p
  loadOverdue()
}

async function openRecord(row) {
  mode.value = 'verify'
  current.value = row
  events.value = []
  form.value = { result: '', verifiedReturnTime: null, note: '' }
  dialog.value = true
  try {
    const res = await checkInProgress(row.requestId)
    events.value = res.data?.events || []
  } catch {
    events.value = []
  }
}

function openOverdue(row) {
  mode.value = 'overdue'
  current.value = row
  events.value = []
  form.value = { result: '', verifiedReturnTime: null, note: '' }
  dialog.value = true
}

function openOnBehalf(row) {
  onBehalfRow.value = row
  onBehalfForm.value = { actualReturnTime: null, note: '' }
  onBehalfDialog.value = true
}

async function submitOnBehalf() {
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
  } finally {
    onBehalfSubmitting.value = false
  }
}

async function onVerify() {
  if (!form.value.result) {
    ElMessage.warning('请选择核验结果')
    return
  }
  verifying.value = true
  try {
    const payload = {
      result: form.value.result,
      verifiedReturnTime: form.value.verifiedReturnTime,
      note: form.value.note
    }
    if (mode.value === 'overdue') {
      await overdueReviewRequest(current.value.requestId, payload)
      ElMessage.success('逾期核实结果已登记')
    } else {
      await verifyCheckInRequest(current.value.requestId, payload)
      ElMessage.success('核验已提交')
    }
    dialog.value = false
    load()
    loadOverdue()
    window.dispatchEvent(new Event('badge:refresh'))
  } finally {
    verifying.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.stu-name { font-size: 13px; font-weight: 600; color: var(--ink-800); line-height: 1.35; }
.stu-no { font-size: 11.5px; color: var(--ink-400); line-height: 1.35; }
.seg-count.is-danger { background: var(--danger-soft); color: var(--danger); }

.dialog-section { margin-top: 20px; }
.dialog-section__title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 650;
  color: var(--ink-900);
}
</style>
