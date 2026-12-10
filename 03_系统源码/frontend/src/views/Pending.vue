<template>
  <el-card>
    <div class="filters">
      <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width: 160px">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="classFilter" placeholder="全部班级" clearable style="width: 170px">
        <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
      </el-select>
      <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                      range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                      style="width: 240px" />
    </div>
    <el-table :data="filteredList" stripe v-loading="loading">
      <template #empty>
        <el-result v-if="error" icon="error" title="加载失败" sub-title="网络或服务异常，请稍后重试">
          <template #extra>
            <el-button type="primary" plain @click="load">重新加载</el-button>
          </template>
        </el-result>
        <el-empty v-else description="暂无待办事项" :image-size="70" />
      </template>
      <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
      <el-table-column prop="typeName" label="假别" width="90" />
      <el-table-column label="请假时段" min-width="170">
        <template #default="{ row }">{{ slotText(row) }}</template>
      </el-table-column>
      <el-table-column label="时长" width="80">
        <template #default="{ row }">{{ formatDays(row) }}</template>
      </el-table-column>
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
        <el-button link type="primary" @click="onPreview(a)">预览</el-button>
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
      <el-button type="success" :loading="actingAction === 'APPROVE'" @click="onApprove('APPROVE')">通过本级</el-button>
      <el-button type="danger" :loading="actingAction === 'REJECT'" @click="onApprove('REJECT')">驳回</el-button>
      <el-button type="warning" :loading="actingAction === 'RETURN'" @click="onApprove('RETURN')">退回补充</el-button>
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
import { ref, computed, onMounted, reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pendingRequests, requestDetail, requestSteps, approveRequest,
  listAttachments, fetchAttachmentBlob, previewAttachmentBlob } from '../api/leave'
import { fmtTime, fmtMinute, roleLabel } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'
import { PERIOD_SLOTS } from '../utils/periodSlots'
import { saveBlob } from '../utils/download'

const list = ref([])
const loading = ref(false)
const error = ref(false)
const typeFilter = ref('')
const classFilter = ref('')
const dateRange = ref([])

const typeOptions = computed(() => [...new Set(list.value.map((r) => r.typeName).filter(Boolean))])
const classOptions = computed(() => [...new Set(list.value.map((r) => r.className).filter(Boolean))])

/** 纯前端本地筛选：假别、班级、请假日期范围；后端待办一次性返回，无需改接口。 */
const filteredList = computed(() => list.value.filter((r) => {
  if (typeFilter.value && r.typeName !== typeFilter.value) return false
  if (classFilter.value && r.className !== classFilter.value) return false
  if (dateRange.value?.length === 2) {
    const day = (r.leaveDate || r.startTime?.slice(0, 10) || '')
    if (day < dateRange.value[0] || day > dateRange.value[1]) return false
  }
  return true
}))
const steps = ref([])
const attachments = ref([])
const dialog = ref(false)
const detail = ref(null)
const comment = ref('')
const currentId = ref(null)
const submitting = ref(false)
// 分动作记录当前提交的操作，避免三个按钮共用一个 loading 互相连带禁用。
const actingAction = ref('')
const preview = reactive({ visible: false, url: '', mime: '', name: '' })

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

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

function formatDays(row) {
  if (!row.periodSlot) return row.days == null ? '—' : `${row.days} 天`
  return '0.5 天'
}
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
  loading.value = true
  error.value = false
  try {
    const res = await pendingRequests({ page: 1, pageSize: 20 })
    list.value = res.data?.items || []
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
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

async function onPreview(a) {
  try {
    const blob = await previewAttachmentBlob(a.id)
    preview.url = URL.createObjectURL(blob)
    preview.mime = blob.type || guessMime(a.fileName)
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

async function onApprove(action) {
  if ((action === 'REJECT' || action === 'RETURN') && !comment.value.trim()) {
    ElMessage.warning('驳回或退回补充时请填写审批意见')
    return
  }
  if (action === 'APPROVE') {
    // 通过属于不可逆流转，先二次确认，避免单击误触直接进入下一级。
    try {
      await ElMessageBox.confirm('确认通过该请假申请？通过后将流转至下一审批节点。', '审批通过', {
        type: 'info',
        confirmButtonText: '确认通过',
        cancelButtonText: '取消'
      })
    } catch (e) {
      return
    }
  }
  submitting.value = true
  actingAction.value = action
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
    window.dispatchEvent(new Event('badge:refresh'))
  } finally {
    submitting.value = false
    actingAction.value = ''
  }
}
</script>

<style scoped>
.filters { display: flex; gap: 8px; margin-bottom: 16px; flex-wrap: wrap; }
.chain { padding-left: 4px; margin: 8px 0 0; }
.step-title { font-weight: 600; }
.step-state { margin-left: 8px; font-size: 12px; color: #6b7789; }
.step-state.active { color: var(--app-primary); font-weight: 600; }
.step-comment { font-size: 12px; color: #606266; margin-top: 2px; }
.reason-tip { margin-top: 12px; }
.att-row { display: flex; align-items: center; gap: 8px; padding: 4px 0; }
.att-name { flex: 1; word-break: break-all; }
.preview-frame { width: 100%; height: 60vh; border: 0; }
.preview-image { max-width: 100%; max-height: 60vh; display: block; margin: 0 auto; }
</style>
