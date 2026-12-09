<template>
  <el-card>
    <div class="bar">
      <h3>我的请假</h3>
      <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
    </div>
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
      <el-table-column label="状态" width="120">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="当前环节" width="130">
        <template #default="{ row }">
          <span v-if="row.status === 'PENDING'">{{ roleLabel(row.currentApproverRoleCode) }}</span>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="row.status === 'RETURNED'" link type="success" @click="onResubmit(row)">修改重提</el-button>
          <el-button v-if="canRenew(row)" link type="primary" @click="onRenew(row)">续假</el-button>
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
      <el-descriptions-item label="假别">{{ detail.typeName }}</el-descriptions-item>
      <el-descriptions-item label="天数（自然日）">{{ detail.days }}</el-descriptions-item>
      <el-descriptions-item label="节数">
          {{ detail.periodCount == null ? '—' : detail.periodCount }}
          <el-tag v-if="detail.scheduleMissing === 1" type="warning" size="small" style="margin-left:6px">
            课表未导入
          </el-tag>
        </el-descriptions-item>
      <el-descriptions-item label="班级">{{ detail.className || '—' }}</el-descriptions-item>
      <el-descriptions-item label="开始时间">{{ fmtTime(detail.startTime) }}</el-descriptions-item>
      <el-descriptions-item label="结束时间">{{ fmtTime(detail.endTime) }}</el-descriptions-item>
      <el-descriptions-item label="请假原因">{{ detail.reason || '—' }}</el-descriptions-item>
      <el-descriptions-item label="驳回/退回说明">{{ detail.rejectReason || '—' }}</el-descriptions-item>
    </el-descriptions>
    <el-timeline v-if="steps.length" style="margin-top:20px">
      <el-timeline-item v-for="s in steps" :key="s.id" :timestamp="s.actedAt || '待处理'">
        第{{ s.roundNo }}轮·节点{{ s.stepNo }}（{{ roleLabel(s.approverRoleCodeSnapshot) }}）：
        {{ actionLabel(s.action) }}<span v-if="s.comment">（{{ s.comment }}）</span>
      </el-timeline-item>
    </el-timeline>

    <el-divider content-position="left">证明材料</el-divider>
    <div v-if="!attachments.length" class="tip">暂无附件</div>
    <div v-for="a in attachments" :key="a.id" class="att-row">
      <span class="att-name">{{ a.fileName }}</span>
      <el-tag v-if="a.isMedical" size="small" type="danger">医疗</el-tag>
      <el-button link type="primary" @click="onDownload(a)">下载</el-button>
    </div>
    <el-upload
      v-if="canAddAttachment"
      :auto-upload="false"
      :show-file-list="false"
      accept=".pdf,.jpg,.jpeg,.png"
      :on-change="onPickFile"
    >
      <el-button size="small" style="margin-top:8px">补充材料</el-button>
    </el-upload>
    <div v-if="canAddAttachment" class="tip">支持 PDF / JPG / PNG，单个不超过 10MB</div>
  </el-drawer>

  <el-dialog v-model="checkInDialog" title="确认返校" width="480px">
    <el-form label-width="100px">
      <el-form-item label="返校时间">
        <el-date-picker v-model="checkInForm.actualReturnTime" type="datetime"
          placeholder="选择实际返校时间" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" />
      </el-form-item>
      <el-form-item label="补充说明">
        <el-input v-model="checkInForm.note" type="textarea" :rows="3" maxlength="500" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="checkInDialog = false">取消</el-button>
      <el-button type="primary" :loading="checkInSubmitting" @click="submitCheckIn">提交确认</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myRequests, requestDetail, requestSteps, revokeRequest, checkInRequest,
  listAttachments, uploadAttachment, fetchAttachmentBlob } from '../api/leave'
import { fmtTime, roleLabel } from '../utils/format'
import { saveBlob } from '../utils/download'

const router = useRouter()
const list = ref([])
const drawer = ref(false)
const detail = ref(null)
const steps = ref([])
const attachments = ref([])
const checkInDialog = ref(false)
const checkInSubmitting = ref(false)
const checkInRow = ref(null)
const checkInForm = reactive({ actualReturnTime: '', note: '' })

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], ON_LEAVE: ['休假中', 'warning'],
  REFERRED: ['转休学办理', 'warning'],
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
const canRenew = (r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)

/** 续假：带着原单 ID 跳到申请页，页面会自动勾选“续假”并关联原单。 */
function onRenew(row) {
  router.push({ path: '/apply', query: { renew: row.id } })
}

async function openDetail(row) {
  detail.value = (await requestDetail(row.id)).data
  steps.value = (await requestSteps(row.id)).data || []
  attachments.value = (await listAttachments(row.id)).data || []
  drawer.value = true
}

/** 只有本人、且申请未终结时可以补充材料。 */
const canAddAttachment = computed(
  () => !!detail.value && ['PENDING', 'APPROVED', 'ON_LEAVE', 'RETURNED'].includes(detail.value.status)
)

async function onPickFile(uploadFile) {
  if (!uploadFile?.raw) return
  try {
    await uploadAttachment(detail.value.id, uploadFile.raw)
    ElMessage.success('附件已上传')
    attachments.value = (await listAttachments(detail.value.id)).data || []
  } catch (e) {
    // 错误信息由拦截器统一提示
  }
}

async function onDownload(a) {
  const blob = await fetchAttachmentBlob(a.id)
  saveBlob(blob, a.fileName)
}

async function onRevoke(row) {
  await ElMessageBox.confirm('确认撤销该申请？', '提示', { type: 'warning' })
  await revokeRequest(row.id)
  ElMessage.success('已撤销')
  load()
}

/** 退回补充后修改重提：跳到申请页并带上原单 ID。 */
function onResubmit(row) {
  router.push({ path: '/apply', query: { resubmit: row.id } })
}

function onCheckIn(row) {
  checkInRow.value = row
  checkInForm.actualReturnTime = formatNow()
  checkInForm.note = ''
  checkInDialog.value = true
}

async function submitCheckIn() {
  if (!checkInForm.actualReturnTime) {
    ElMessage.warning('请选择返校时间')
    return
  }
  checkInSubmitting.value = true
  try {
    await checkInRequest(checkInRow.value.id, {
      actualReturnTime: checkInForm.actualReturnTime,
      note: checkInForm.note
    })
    ElMessage.success('已提交，等待辅导员核验')
    checkInDialog.value = false
    load()
  } finally {
    checkInSubmitting.value = false
  }
}

function formatNow() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.muted { color: #c0c4cc; }
.tip { font-size: 12px; color: #909399; }
.att-row { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
.att-name { flex: 1; word-break: break-all; }
</style>
