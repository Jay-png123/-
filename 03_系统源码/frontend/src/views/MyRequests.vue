<template>
  <el-card>
    <div class="bar">
      <h3>我的请假</h3>
      <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
    </div>
    <el-table :data="list" stripe>
      <el-table-column prop="requestNo" label="单号" width="170" />
      <el-table-column prop="typeName" label="假别" width="90" />
      <el-table-column prop="startTime" label="开始" width="170" />
      <el-table-column prop="endTime" label="结束" width="170" />
      <el-table-column prop="days" label="天数" width="80" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="canRevoke(row)" link type="warning" @click="onRevoke(row)">撤销</el-button>
          <el-button v-if="canCheckIn(row)" link type="success" @click="onCheckIn(row)">销假</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <el-drawer v-model="drawer" title="申请详情" size="420px">
    <el-descriptions :column="1" border v-if="detail">
      <el-descriptions-item label="单号">{{ detail.requestNo }}</el-descriptions-item>
      <el-descriptions-item label="状态">{{ statusLabel(detail.status) }}</el-descriptions-item>
      <el-descriptions-item label="开始时间">{{ detail.startTime }}</el-descriptions-item>
      <el-descriptions-item label="结束时间">{{ detail.endTime }}</el-descriptions-item>
      <el-descriptions-item label="请假原因">{{ detail.reason }}</el-descriptions-item>
      <el-descriptions-item label="驳回/退回说明">{{ detail.rejectReason || '—' }}</el-descriptions-item>
    </el-descriptions>
    <el-timeline v-if="steps.length" style="margin-top:20px">
      <el-timeline-item v-for="s in steps" :key="s.id" :timestamp="s.actedAt || '待处理'">
        节点{{ s.stepNo }}：{{ actionLabel(s.action) }}<span v-if="s.comment">（{{ s.comment }}）</span>
      </el-timeline-item>
    </el-timeline>
  </el-drawer>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myRequests, requestDetail, requestSteps, revokeRequest, checkInRequest } from '../api/leave'

const router = useRouter()
const list = ref([])
const drawer = ref(false)
const detail = ref(null)
const steps = ref([])

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], ON_LEAVE: ['休假中', 'warning'],
  COMPLETED: ['已销假', 'success'], ARCHIVED: ['已归档', 'info']
}
const statusLabel = (s) => statusMap[s]?.[0] || s
const statusType = (s) => statusMap[s]?.[1] || 'info'
const actionLabel = (a) => ({ APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充' }[a] || '待处理')

async function load() {
  const res = await myRequests()
  list.value = res.data || []
}
onMounted(load)

const canRevoke = (r) => ['PENDING', 'APPROVED'].includes(r.status)
const canCheckIn = (r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)

async function openDetail(row) {
  detail.value = (await requestDetail(row.id)).data
  steps.value = (await requestSteps(row.id)).data || []
  drawer.value = true
}

async function onRevoke(row) {
  await ElMessageBox.confirm('确认撤销该申请？', '提示', { type: 'warning' })
  await revokeRequest(row.id)
  ElMessage.success('已撤销')
  load()
}

async function onCheckIn(row) {
  await ElMessageBox.confirm('确认登记返校销假？', '提示', { type: 'info' })
  await checkInRequest(row.id)
  ElMessage.success('已销假')
  load()
}
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
</style>
