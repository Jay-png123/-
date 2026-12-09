<template>
  <el-card>
    <div class="page-header">
      <h3>销假待办</h3>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-table :data="list" stripe v-loading="loading">
      <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
      <el-table-column prop="studentName" label="学生姓名" width="100" />
      <el-table-column prop="studentNo" label="学号" width="120" />
      <el-table-column prop="className" label="班级" width="120" />
      <el-table-column prop="leaveTypeName" label="假别" width="90" />
      <el-table-column label="请假开始" width="150"><template #default="{ row }">{{ fmtTime(row.leaveStartTime) }}</template></el-table-column>
      <el-table-column label="请假结束" width="150"><template #default="{ row }">{{ fmtTime(row.leaveEndTime) }}</template></el-table-column>
      <el-table-column label="申报返校时间" width="160"><template #default="{ row }">{{ fmtTime(row.studentReportedReturnTime) }}</template></el-table-column>
      <el-table-column label="学生确认时间" width="160"><template #default="{ row }">{{ fmtTime(row.studentConfirmedAt) }}</template></el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType(row.checkInStatus)">{{ statusLabel(row.checkInStatus) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button link type="primary" @click="openRecord(row)">核验</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      class="pagination"
      layout="total, prev, pager, next"
      :total="total"
      :page-size="pageSize"
      :current-page="page"
      @current-change="onPageChange"
    />
  </el-card>

  <el-dialog v-model="dialog" title="销假核验" width="720px">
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

      <h4 class="section-title">事件历史</h4>
      <el-table :data="events" stripe size="small">
        <el-table-column label="事件类型" width="150">
          <template #default="{ row }">{{ eventTypeLabel(row.eventType) }}</template>
        </el-table-column>
        <el-table-column prop="result" label="结果" width="150" />
        <el-table-column label="返校时间" width="160"><template #default="{ row }">{{ fmtTime(row.reportedReturnTime) }}</template></el-table-column>
        <el-table-column prop="note" label="说明" min-width="160" show-overflow-tooltip />
        <el-table-column label="发生时间" width="160"><template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template></el-table-column>
        <el-table-column prop="operatorRole" label="操作人角色" width="120" />
      </el-table>

      <el-form class="verify-form" label-width="110px">
        <el-form-item label="核验结果">
          <el-select v-model="form.result" placeholder="请选择核验结果" style="width: 220px">
            <el-option label="已返校" value="RETURNED" />
            <el-option label="未返校" value="NOT_RETURNED" />
            <el-option label="无法核实" value="UNABLE_TO_VERIFY" />
            <el-option label="日期不一致" value="DATE_DISCREPANCY" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.result === 'RETURNED'" label="核实返校时间">
          <el-date-picker
            v-model="form.verifiedReturnTime"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择核实返校时间"
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="核验说明">
          <el-input v-model="form.note" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
      </el-form>
    </template>
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button
        type="primary"
        :loading="verifying"
        :disabled="verifying"
        @click="onVerify"
      >提交核验</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { checkInPending, checkInProgress, verifyCheckInRequest } from '../api/leave'
import { fmtTime } from '../utils/format'

const list = ref([])
const events = ref([])
const loading = ref(false)
const verifying = ref(false)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const dialog = ref(false)
const current = ref(null)

const statusMap = {
  WAITING_COUNSELOR: ['待核验', 'warning'],
  FOLLOW_UP: ['跟进中', 'info'],
  COMPLETED: ['已销假', 'success']
}
const statusLabel = (s) => statusMap[s]?.[0] || s
const statusType = (s) => statusMap[s]?.[1] || 'info'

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
  try {
    const res = await checkInPending({ page: page.value, pageSize: pageSize.value })
    list.value = res.data?.items || []
    total.value = res.data?.total || 0
  } finally {
    loading.value = false
  }
}

function onPageChange(p) {
  page.value = p
  load()
}

async function openRecord(row) {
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

async function onVerify() {
  if (!form.value.result) {
    ElMessage.warning('请选择核验结果')
    return
  }
  verifying.value = true
  try {
    await verifyCheckInRequest(current.value.requestId, {
      result: form.value.result,
      verifiedReturnTime: form.value.verifiedReturnTime,
      note: form.value.note
    })
    ElMessage.success('核验已提交')
    dialog.value = false
    load()
  } finally {
    verifying.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.pagination { margin-top: 16px; justify-content: flex-end; }
.section-title { margin: 18px 0 10px; }
.verify-form { margin-top: 18px; }
</style>
