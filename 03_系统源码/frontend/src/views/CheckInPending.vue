<template>
  <el-card>
    <div class="filters">
      <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width: 160px">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="classFilter" placeholder="全部班级" clearable style="width: 170px">
        <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
      </el-select>
    </div>
    <el-tabs v-model="tab" @tab-change="onTab">
      <el-tab-pane label="待核验" name="verify">
        <el-table :data="filteredList" stripe v-loading="loading">
          <el-table-column prop="requestNo" label="单号" width="190" show-overflow-tooltip />
          <el-table-column label="学生" width="140">
            <template #default="{ row }">{{ row.studentName }}<span class="no">{{ row.studentNo }}</span></template>
          </el-table-column>
          <el-table-column prop="className" label="班级" width="140" />
          <el-table-column prop="leaveTypeName" label="假别" width="80" />
          <el-table-column label="请假结束" width="150">
            <template #default="{ row }">{{ fmtTime(row.leaveEndTime) }}</template>
          </el-table-column>
          <el-table-column label="学生确认时间" width="150">
            <template #default="{ row }">{{ fmtTime(row.studentConfirmedAt) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="statusType(row.checkInStatus)">{{ statusLabel(row.checkInStatus) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRecord(row)">核验</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </el-empty>
        <el-pagination class="pagination" layout="total, prev, pager, next" :total="total"
                       :page-size="pageSize" :current-page="page" @current-change="onPageChange" />
      </el-tab-pane>

      <el-tab-pane name="overdue">
        <template #label>
          <span>待销假</span>
          <el-tag v-if="overdueTotal" type="danger" size="small" style="margin-left:6px">{{ overdueTotal }}</el-tag>
        </template>
        <el-table :data="filteredOverdue" stripe v-loading="loading2">
          <el-table-column prop="requestNo" label="单号" width="190" show-overflow-tooltip />
          <el-table-column label="学生" width="140">
            <template #default="{ row }">{{ row.studentName }}<span class="no">{{ row.studentNo }}</span></template>
          </el-table-column>
          <el-table-column prop="className" label="班级" width="140" />
          <el-table-column prop="leaveTypeName" label="假别" width="80" />
          <el-table-column label="应返校时间" width="150">
            <template #default="{ row }">{{ fmtTime(row.leaveEndTime) }}</template>
          </el-table-column>
          <el-table-column label="逾期" width="110">
            <template #default="{ row }">
              <el-tag :type="row.overdueDays > 3 ? 'danger' : 'warning'">已逾期 {{ row.overdueDays }} 天</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="说明" min-width="200">
            <template #default>
              <span class="muted">学生尚未确认返校，请提醒本人办理销假</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button link type="primary" @click="openOverdue(row)">登记核实</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!loading2 && error2" description="加载失败，请点击重试" :image-size="70">
          <el-button type="primary" plain @click="loadOverdue">重新加载</el-button>
        </el-empty>
        <el-pagination class="pagination" layout="total, prev, pager, next" :total="overdueTotal"
                       :page-size="overduePageSize" :current-page="overduePage" @current-change="onOverduePage" />
      </el-tab-pane>
    </el-tabs>
  </el-card>

  <el-dialog v-model="dialog" :title="mode === 'overdue' ? '逾期核实登记' : '销假核验'" width="720px">
    <template v-if="current">
      <el-descriptions :column="2" border>
        <el-descriptions-item label="单号">{{ current.requestNo }}</el-descriptions-item>
        <el-descriptions-item label="学生">{{ current.studentName }}（{{ current.studentNo }}）</el-descriptions-item>
        <el-descriptions-item label="班级">{{ current.className }}</el-descriptions-item>
        <el-descriptions-item label="假别">{{ current.leaveTypeName }}</el-descriptions-item>
        <el-descriptions-item label="请假开始">{{ fmtTime(current.leaveStartTime) }}</el-descriptions-item>
        <el-descriptions-item label="请假结束">{{ fmtTime(current.leaveEndTime) }}</el-descriptions-item>
        <el-descriptions-item label="申报返校时间">{{ fmtTime(current.studentReportedReturnTime) }}</el-descriptions-item>
        <el-descriptions-item label="学生确认时间">{{ fmtTime(current.studentConfirmedAt) }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="events" stripe size="small" style="margin-top:14px">
        <el-table-column label="事件" width="140">
          <template #default="{ row }">{{ eventTypeLabel(row.eventType) }}</template>
        </el-table-column>
        <el-table-column prop="result" label="结果" width="140" />
        <el-table-column label="返校时间" width="150">
          <template #default="{ row }">{{ fmtTime(row.reportedReturnTime) }}</template>
        </el-table-column>
        <el-table-column prop="note" label="说明" min-width="140" show-overflow-tooltip />
        <el-table-column label="发生时间" width="150">
          <template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template>
        </el-table-column>
      </el-table>

      <el-form style="margin-top:16px" label-width="110px">
        <el-form-item label="核验结果">
          <el-select v-model="form.result" placeholder="请选择核验结果" style="width: 220px">
            <el-option label="已返校" value="RETURNED" />
            <el-option label="未返校" value="NOT_RETURNED" />
            <el-option label="无法核实" value="UNABLE_TO_VERIFY" />
            <el-option label="日期不一致" value="DATE_DISCREPANCY" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.result === 'RETURNED'" label="核实返校时间">
          <el-date-picker v-model="form.verifiedReturnTime" type="datetime"
                          value-format="YYYY-MM-DDTHH:mm:ss" placeholder="选择核实返校时间" style="width: 220px" />
        </el-form-item>
        <el-form-item label="核验说明">
          <el-input v-model="form.note" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
      </el-form>
    </template>
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button type="primary" :loading="verifying" :disabled="verifying" @click="onVerify">提交核验</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { checkInPending, checkInProgress, verifyCheckInRequest, checkInOverdue,
  overdueReviewRequest } from '../api/leave'
import { fmtTime } from '../utils/format'
import { checkInStatusLabel as statusLabel, checkInStatusType as statusType } from '../utils/leaveStatus'

const tab = ref('verify')
const typeFilter = ref('')
const classFilter = ref('')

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

const eventTypeMap = {
  STUDENT_CONFIRMED: '学生确认返校',
  COUNSELOR_VERIFIED: '辅导员核验',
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
.pagination { margin-top: 16px; justify-content: flex-end; }
.filters { display: flex; gap: 8px; margin-bottom: 16px; flex-wrap: wrap; }
.no { color: #6b7789; margin-left: 6px; font-size: 12px; }
.muted { color: #6b7789; }
</style>
