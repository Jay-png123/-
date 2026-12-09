<template>
  <el-card>
    <h3>审批待办</h3>
    <el-table :data="list" stripe>
      <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
      <el-table-column prop="typeName" label="假别" width="90" />
      <el-table-column label="开始" width="150">
        <template #default="{ row }">{{ fmtTime(row.startTime) }}</template>
      </el-table-column>
      <el-table-column label="结束" width="150">
        <template #default="{ row }">{{ fmtTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column prop="days" label="天数" width="70" />
      <el-table-column prop="className" label="申请班级" width="150" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">处理</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <el-dialog v-model="dialog" title="审批处理" width="520px">
    <el-descriptions :column="1" border v-if="detail">
      <el-descriptions-item label="单号">{{ detail.requestNo }}</el-descriptions-item>
      <el-descriptions-item label="申请学生">{{ detail.studentName }}（{{ detail.className }}）</el-descriptions-item>
      <el-descriptions-item label="假别">{{ detail.typeName }}</el-descriptions-item>
      <el-descriptions-item label="开始">{{ fmtTime(detail.startTime) }}</el-descriptions-item>
      <el-descriptions-item label="结束">{{ fmtTime(detail.endTime) }}</el-descriptions-item>
      <el-descriptions-item label="天数（自然日）">{{ detail.days }}</el-descriptions-item>
      <el-descriptions-item label="节数">{{ detail.periodCount == null ? '—' : detail.periodCount }}</el-descriptions-item>
      <el-descriptions-item label="原因">{{ detail.reason || '该节点不可见' }}</el-descriptions-item>
    </el-descriptions>
    <el-form style="margin-top:16px" label-width="80px">
      <el-form-item label="审批意见">
        <el-input v-model="comment" type="textarea" :rows="3" maxlength="500" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button type="success" @click="onApprove('APPROVE')">通过</el-button>
      <el-button type="danger" @click="onApprove('REJECT')">驳回</el-button>
      <el-button type="warning" @click="onApprove('RETURN')">退回补充</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { pendingRequests, requestDetail, approveRequest } from '../api/leave'
import { fmtTime } from '../utils/format'

const list = ref([])
const dialog = ref(false)
const detail = ref(null)
const comment = ref('')
const currentId = ref(null)

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], REFERRED: ['转休学办理', 'warning'],
  COMPLETED: ['已销假', 'success'], ARCHIVED: ['已归档', 'info']
}
const statusLabel = (s) => statusMap[s]?.[0] || s
const statusType = (s) => statusMap[s]?.[1] || 'info'

async function load() {
  const res = await pendingRequests()
  list.value = res.data || []
}
onMounted(load)

async function openDetail(row) {
  detail.value = (await requestDetail(row.id)).data
  currentId.value = row.id
  comment.value = ''
  dialog.value = true
}

async function onApprove(action) {
  await approveRequest(currentId.value, { action, comment: comment.value })
  ElMessage.success('已提交审批结果')
  dialog.value = false
  load()
}
</script>
