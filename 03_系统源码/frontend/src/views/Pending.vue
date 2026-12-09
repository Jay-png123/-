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

  <el-dialog v-model="dialog" title="审批处理" width="580px">
    <el-descriptions :column="1" border v-if="detail">
      <el-descriptions-item label="单号">{{ detail.requestNo }}</el-descriptions-item>
      <el-descriptions-item label="申请学生">{{ detail.studentName }}（{{ detail.className }}）</el-descriptions-item>
      <el-descriptions-item label="假别">{{ detail.typeName }}</el-descriptions-item>
      <el-descriptions-item label="开始">{{ fmtTime(detail.startTime) }}</el-descriptions-item>
      <el-descriptions-item label="结束">{{ fmtTime(detail.endTime) }}</el-descriptions-item>
      <el-descriptions-item label="天数（自然日）">{{ detail.days }}</el-descriptions-item>
      <el-descriptions-item label="节数">
          {{ detail.periodCount == null ? '—' : detail.periodCount }}
          <el-tag v-if="detail.scheduleMissing === 1" type="warning" size="small" style="margin-left:6px">
            课表未导入
          </el-tag>
        </el-descriptions-item>
      <el-descriptions-item label="原因">{{ detail.reason || '—' }}</el-descriptions-item>
    </el-descriptions>

    <template v-if="steps.length">
      <el-divider content-position="left">
        审批流程（第 {{ detail?.roundNo }} 轮，当前第 {{ currentIndex }} 级 / 共 {{ currentRoundSteps.length }} 级）
      </el-divider>
      <el-timeline class="chain">
        <el-timeline-item
          v-for="s in steps"
          :key="s.id"
          :type="stepType(s)"
          :hollow="!s.action"
        >
          <span class="step-title">{{ s.roundNo }} 轮 · 第 {{ s.stepNo }} 级 · {{ roleLabel(s.approverRoleCodeSnapshot) }}</span>
          <span class="step-state" :class="{ active: !s.action && s.stepNo === currentIndex }">
            {{ stepState(s) }}
          </span>
          <div v-if="s.comment" class="step-comment">意见：{{ s.comment }}</div>
        </el-timeline-item>
      </el-timeline>
    </template>

    <template v-if="attachments.length">
      <el-divider content-position="left">证明材料</el-divider>
      <div v-for="a in attachments" :key="a.id" class="att-row">
        <span class="att-name">{{ a.fileName }}</span>
        <el-tag v-if="a.isMedical" size="small" type="danger">医疗</el-tag>
        <el-button link type="primary" @click="onDownload(a)">下载</el-button>
      </div>
    </template>

    <el-alert
      v-if="detail && !detail.reason"
      type="info"
      :closable="false"
      class="reason-tip"
      title="按岗位可见范围配置，本级不展示请假原因"
      show-icon
    />

    <el-form style="margin-top:16px" label-width="80px">
      <el-form-item label="审批意见">
        <el-input
          v-model="comment"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="通过可留空；驳回或退回补充请写明理由"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button type="success" :loading="submitting" @click="onApprove('APPROVE')">通过本级</el-button>
      <el-button type="danger" :loading="submitting" @click="onApprove('REJECT')">驳回</el-button>
      <el-button type="warning" :loading="submitting" @click="onApprove('RETURN')">退回补充</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { pendingRequests, requestDetail, requestSteps, approveRequest,
  listAttachments, fetchAttachmentBlob } from '../api/leave'
import { fmtTime, roleLabel } from '../utils/format'
import { saveBlob } from '../utils/download'

const list = ref([])
const steps = ref([])
const attachments = ref([])
const dialog = ref(false)
const detail = ref(null)
const comment = ref('')
const currentId = ref(null)
const submitting = ref(false)

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], REFERRED: ['转休学办理', 'warning'],
  COMPLETED: ['已销假', 'success'], ARCHIVED: ['已归档', 'info']
}
const statusLabel = (s) => statusMap[s]?.[0] || s
const statusType = (s) => statusMap[s]?.[1] || 'info'

/** 当前轮次的节点；退回重提后上一轮节点作为历史展示。 */
const currentRoundSteps = computed(
  () => steps.value.filter((s) => s.roundNo === detail.value?.roundNo)
)

/** 当前待处理的是本轮第几级（没有待处理节点时等于本轮总级数）。 */
const currentIndex = computed(() => {
  const i = currentRoundSteps.value.findIndex((s) => !s.action)
  return i >= 0 ? i + 1 : currentRoundSteps.value.length
})

const actionLabels = { APPROVE: '已通过', REJECT: '已驳回', RETURN: '退回补充' }
function stepState(s) {
  if (s.roundNo !== detail.value?.roundNo) {
    return s.action ? `上一轮：${actionLabels[s.action] || s.action}` : '上一轮未处理'
  }
  if (s.action) return actionLabels[s.action] || s.action
  return s.stepNo === currentIndex.value ? '待本级处理' : '未开始'
}
function stepType(s) {
  if (!s.action) return 'primary'
  return s.action === 'APPROVE' ? 'success' : 'danger'
}

async function load() {
  const res = await pendingRequests()
  list.value = res.data || []
}
onMounted(load)

async function openDetail(row) {
  detail.value = (await requestDetail(row.id)).data
  steps.value = (await requestSteps(row.id)).data || []
  attachments.value = (await listAttachments(row.id)).data || []
  currentId.value = row.id
  comment.value = ''
  dialog.value = true
}

async function onDownload(a) {
  const blob = await fetchAttachmentBlob(a.id)
  saveBlob(blob, a.fileName)
}

async function onApprove(action) {
  if ((action === 'REJECT' || action === 'RETURN') && !comment.value.trim()) {
    ElMessage.warning('驳回或退回补充时请填写审批意见')
    return
  }
  submitting.value = true
  try {
    await approveRequest(currentId.value, { action, comment: comment.value })
    const tips = {
      APPROVE: '本级已通过，单据自动流转到下一级（若已到末级则流程结束）',
      REJECT: '已驳回，流程结束',
      RETURN: '已退回补充'
    }
    ElMessage.success(tips[action])
    dialog.value = false
    load()
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.chain { padding-left: 4px; margin: 8px 0 0; }
.step-title { font-weight: 600; }
.step-state { margin-left: 8px; font-size: 12px; color: #909399; }
.step-state.active { color: #409eff; font-weight: 600; }
.step-comment { font-size: 12px; color: #606266; margin-top: 2px; }
.reason-tip { margin-top: 12px; }
.att-row { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
.att-name { flex: 1; word-break: break-all; }
</style>
