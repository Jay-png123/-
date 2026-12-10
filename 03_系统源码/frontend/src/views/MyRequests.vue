<template>
  <el-card>
    <div class="bar">
      <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
    </div>
    <div class="filters">
      <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width: 160px">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 160px">
        <el-option v-for="s in statusOptions" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
    </div>
    <el-table :data="filteredList" stripe v-loading="loading">
      <template #empty>
        <el-result v-if="error" icon="error" title="加载失败" sub-title="网络或服务异常，请稍后重试">
          <template #extra>
            <el-button type="primary" plain @click="load">重新加载</el-button>
          </template>
        </el-result>
        <el-empty v-else description="还没有请假记录，点击右上角新建请假" :image-size="70" />
      </template>
      <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
      <el-table-column prop="typeName" label="假别" width="90" />
      <el-table-column label="请假时段" min-width="170">
        <template #default="{ row }">{{ slotText(row) }}</template>
      </el-table-column>
      <el-table-column label="时长" width="80">
        <template #default="{ row }">{{ formatDays(row) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="120">
        <template #default="{ row }">
          <el-tag class="status-link" :type="statusType(row.status)" @click="openDetail(row)">{{ statusLabel(row.status) }}</el-tag>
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
      <el-descriptions-item label="请假时间" :span="2">{{ slotText(detail) }}</el-descriptions-item>
      <el-descriptions-item label="时长">{{ formatDays(detail) }}</el-descriptions-item>
      <el-descriptions-item label="是否离校">{{ detail.offCampus === 'YES' ? '离校' : '不离校' }}</el-descriptions-item>
      <el-descriptions-item v-if="detail.offCampus === 'YES'" label="离校时间">{{ fmtTime(detail.departureTime) }}</el-descriptions-item>
      <el-descriptions-item v-if="detail.offCampus === 'YES'" label="计划返校时间">{{ fmtTime(detail.plannedReturnTime) }}</el-descriptions-item>
      <el-descriptions-item v-if="detail.offCampus === 'YES'" label="外出地点">{{ detail.destination || '—' }}</el-descriptions-item>
      <el-descriptions-item label="节数">
          {{ detail.periodCount == null ? '—' : detail.periodCount }}
          <el-tag v-if="detail.scheduleMissing === 1" type="warning" size="small" style="margin-left:6px">
            课表未导入
          </el-tag>
        </el-descriptions-item>
      <el-descriptions-item label="班级">{{ detail.className || '—' }}</el-descriptions-item>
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
      <el-button link type="primary" @click="onPreview(a)">预览</el-button>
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

  <el-dialog v-model="preview.visible" :title="preview.name" width="820px" @closed="closePreview">
    <iframe v-if="preview.mime === 'application/pdf'" :src="preview.url" class="preview-frame" title="附件预览" />
    <img v-else-if="preview.mime.startsWith('image/')" :src="preview.url" class="preview-image" alt="附件预览" />
    <el-alert v-else type="info" :closable="false" title="该文件类型不支持在线预览，请下载后查看" />
    <template #footer>
      <el-button @click="preview.visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myRequests, requestDetail, requestSteps, revokeRequest, checkInRequest,
  listAttachments, uploadAttachment, fetchAttachmentBlob, previewAttachmentBlob } from '../api/leave'
import { fmtTime, fmtMinute, nowInput, roleLabel } from '../utils/format'
import { REQUEST_STATUS, requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'
import { PERIOD_SLOTS } from '../utils/periodSlots'
import { saveBlob } from '../utils/download'

const router = useRouter()
const route = useRoute()
const list = ref([])
const loading = ref(false)
const typeFilter = ref('')
const statusFilter = ref('')

const typeOptions = computed(() => [...new Set(list.value.map((r) => r.typeName).filter(Boolean))])
const statusOptions = Object.entries(REQUEST_STATUS).map(([value, v]) => ({ value, label: v.label }))

/** 纯前端本地筛选：假别、申请状态。 */
const filteredList = computed(() => list.value.filter((r) =>
  (!typeFilter.value || r.typeName === typeFilter.value)
  && (!statusFilter.value || r.status === statusFilter.value)))
const error = ref(false)
const drawer = ref(false)
const detail = ref(null)
const steps = ref([])
const attachments = ref([])
const checkInDialog = ref(false)
const checkInSubmitting = ref(false)
const checkInRow = ref(null)
const checkInForm = reactive({ actualReturnTime: '', note: '' })
const preview = reactive({ visible: false, url: '', mime: '', name: '' })

const actionLabel = (a) => ({ APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充' }[a] || '待处理')

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

function formatDays(row) {
  if (!row.periodSlot) return row.days == null ? '—' : `${row.days} 天`
  return '0.5 天'
}

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await myRequests({ page: 1, pageSize: 20 })
    list.value = res.data?.items || []
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}
onMounted(async () => {
  await load()
  // 从通知跳转过来时，自动打开对应单据的详情抽屉。
  const qid = Number(route.query.id)
  if (qid) {
    const row = list.value.find((r) => r.id === qid)
    if (row) openDetail(row)
  }
})

const canRevoke = (r) => ['PENDING', 'APPROVED'].includes(r.status) && !started(r)
const canCheckIn = (r) => r.offCampus === 'YES' && ['APPROVED', 'ON_LEAVE'].includes(r.status) && started(r) && !r.checkInStatus
const canRenew = (r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)

function parseTime(value) {
  if (!value) return null
  const ts = new Date(String(value).replace(' ', 'T')).getTime()
  return Number.isNaN(ts) ? null : ts
}

function started(r) {
  const t = parseTime(r.startTime)
  return t !== null && t <= Date.now()
}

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

async function onPreview(a) {
  try {
    const blob = await previewAttachmentBlob(a.id)
    const mime = blob.type || guessMime(a.fileName)
    preview.url = URL.createObjectURL(blob)
    preview.mime = mime
    preview.name = a.fileName
    preview.visible = true
  } catch (e) {
    ElMessage.error('预览失败，请下载后查看')
  }
}

function guessMime(name) {
  const n = String(name || '').toLowerCase()
  if (n.endsWith('.pdf')) return 'application/pdf'
  if (n.endsWith('.png')) return 'image/png'
  if (n.endsWith('.jpg') || n.endsWith('.jpeg')) return 'image/jpeg'
  return 'application/octet-stream'
}

function closePreview() {
  if (preview.url) URL.revokeObjectURL(preview.url)
  preview.url = ''
  preview.mime = ''
  preview.name = ''
}

async function onRevoke(row) {
  try {
    await ElMessageBox.confirm('确认撤销该申请？', '提示', { type: 'warning' })
  } catch (e) {
    return // 用户取消，不执行撤销
  }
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
  checkInForm.actualReturnTime = nowInput()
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
</script>

<style scoped>
.bar { display: flex; justify-content: flex-end; align-items: center; margin-bottom: 16px; }
.filters { display: flex; gap: 8px; margin-bottom: 16px; flex-wrap: wrap; }
.tip { font-size: 12px; color: var(--app-text-3); }
.att-row { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
.att-name { flex: 1; word-break: break-all; }
.preview-frame { width: 100%; height: 60vh; border: 0; }
.preview-image { max-width: 100%; max-height: 60vh; display: block; margin: 0 auto; }
.status-link { cursor: pointer; }
</style>
