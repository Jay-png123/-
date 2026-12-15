<template>
  <PageHeader
    title="我的请假"
  >
    <template #actions>
      <el-button type="primary" @click="router.push('/apply')">
        <el-icon><Plus /></el-icon>新建请假
      </el-button>
    </template>
  </PageHeader>

  <section class="panel list-card">
    <div class="filterbar">
      <div class="segmented" role="tablist" aria-label="按状态筛选">
        <button
          v-for="chip in statusChips"
          :key="chip.value || 'all'"
          type="button"
          role="tab"
          class="segmented__item"
          :class="{ 'is-active': statusFilter === chip.value }"
          :aria-selected="statusFilter === chip.value"
          @click="pickStatus(chip.value)"
        >
          {{ chip.label }}
        </button>
      </div>
      <el-select v-model="typeFilter" placeholder="全部假别" clearable class="filter" @change="onFilterChange">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-button v-if="typeFilter || statusFilter" link @click="resetFilters">
        <el-icon><RefreshLeft /></el-icon>清除筛选
      </el-button>
      <div class="filterbar__spacer" />
      <span class="filterbar__count">共 <b>{{ total }}</b> 条</span>
    </div>

    <el-table class="desktop-table" :data="filteredList" v-loading="loading">
      <template #empty>
        <div v-if="error" class="ui-empty">
          <div class="ui-empty__icon"><el-icon><WarningFilled /></el-icon></div>
          <div class="ui-empty__title">列表加载失败</div>
          <p class="ui-empty__desc">网络或服务异常，请稍后重试。</p>
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </div>
        <EmptyState v-else-if="hasFilter" icon="Filter" title="没有符合条件的记录" :desc="filterHint">
          <el-button plain @click="resetFilters">清除筛选</el-button>
        </EmptyState>
        <EmptyState v-else icon="DocumentAdd" title="还没有请假记录">
          <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
        </EmptyState>
      </template>

      <el-table-column label="单号" min-width="150">
        <template #default="{ row }"><RequestNo :value="row.requestNo" /></template>
      </el-table-column>
      <el-table-column prop="typeName" label="假别" width="88" />
      <el-table-column label="请假时间" min-width="210">
        <template #default="{ row }">
          <div class="cell-main">{{ slotText(row) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="时长" width="86">
        <template #default="{ row }"><span class="tabular">{{ formatDays(row) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="112">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="当前环节" width="120" class-name="col-hide-md">
        <template #default="{ row }">
          <span class="stage">{{ stageText(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="132" align="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-dropdown v-if="hasActions(row)" trigger="click" @command="(cmd) => onRowCommand(cmd, row)">
            <el-button link class="more-btn">更多<el-icon><ArrowDown /></el-icon></el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="row.status === 'RETURNED'" command="resubmit">修改重提</el-dropdown-item>
                <el-dropdown-item v-if="canRenew(row)" command="renew">续假</el-dropdown-item>
                <el-dropdown-item v-if="canCheckIn(row)" command="checkin">确认返校</el-dropdown-item>
                <el-dropdown-item v-if="canRevoke(row)" command="revoke" divided>撤销申请</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>

    <!-- 小屏用卡片列表替代横向滚动的表格 -->
    <div class="mobile-cards">
      <article
        v-for="row in filteredList"
        :key="row.id"
        class="mobile-card"
        role="button"
        tabindex="0"
        :aria-label="`${row.requestNo} ${row.typeName} ${statusLabel(row.status)}`"
        @click="openDetail(row)"
        @keydown.enter.prevent="openDetail(row)"
        @keydown.space.prevent="openDetail(row)"
      >
        <div class="mc-head">
          <span class="mc-type">{{ row.typeName }}</span>
          <StatusTag :status="row.status" size="small" />
          <span class="mc-days">{{ formatDays(row) }}</span>
        </div>
        <div class="mc-time">{{ slotText(row) }}</div>
        <div class="mc-foot">
          <RequestNo :value="row.requestNo" />
          <span class="mc-more">查看详情<el-icon><ArrowRight /></el-icon></span>
        </div>
      </article>
      <EmptyState v-if="!loading && !filteredList.length && hasFilter" icon="Filter" title="没有符合条件的记录" :desc="filterHint">
        <el-button plain @click="resetFilters">清除筛选</el-button>
      </EmptyState>
      <EmptyState v-else-if="!loading && !filteredList.length" icon="DocumentAdd" title="还没有请假记录">
        <el-button type="primary" @click="router.push('/apply')">新建请假</el-button>
      </EmptyState>
    </div>

    <el-pagination
      v-if="total > pageSize"
      layout="total, prev, pager, next"
      :total="total"
      :page-size="pageSize"
      :current-page="page"
      @current-change="onPage"
    />
  </section>

  <!-- 详情抽屉 -->
  <el-drawer v-model="drawer" :with-header="false" size="600px" class="detail-drawer" @close="onDetailClosed">
    <template v-if="detail">
      <header class="drawer-head">
        <div class="drawer-head-main">
          <div class="drawer-eyebrow">请假申请</div>
          <h2 class="drawer-title">{{ detail.typeName }} · {{ formatDays(detail) }}</h2>
          <RequestNo :value="detail.requestNo" />
        </div>
        <button class="drawer-close" type="button" aria-label="关闭" @click="drawer = false">
          <el-icon><Close /></el-icon>
        </button>
      </header>

      <div class="drawer-scroll">
        <div v-if="banner" class="status-banner" :class="`banner-${banner.tone}`">
          <el-icon><component :is="banner.icon" /></el-icon>
          <div>
            <b>{{ banner.title }}</b>
            <p v-if="banner.desc">{{ banner.desc }}</p>
          </div>
        </div>

        <section class="drawer-section">
          <h4 class="drawer-section-title">基本信息</h4>
          <div class="ui-info-grid">
            <div class="ui-kv"><label>请假类别</label><div>{{ detail.typeName }}</div></div>
            <div class="ui-kv"><label>申请时长</label><div>{{ formatDays(detail) }}</div></div>
            <div class="ui-kv span-2"><label>请假时间</label><div>{{ slotText(detail) }}</div></div>
            <div class="ui-kv"><label>是否离校</label><div>{{ detail.offCampus === 'YES' ? '离校' : '不离校' }}</div></div>
            <div class="ui-kv"><label>所属班级</label><div>{{ detail.className || '—' }}</div></div>
            <template v-if="detail.offCampus === 'YES'">
              <div v-if="detail.departureTime && detail.departureTime !== detail.startTime" class="ui-kv"><label>离校时间</label><div>{{ fmtTime(detail.departureTime) }}</div></div>
              <div v-if="detail.plannedReturnTime && detail.plannedReturnTime !== detail.endTime" class="ui-kv"><label>计划返校</label><div>{{ fmtTime(detail.plannedReturnTime) }}</div></div>
              <div class="ui-kv span-2"><label>外出地点</label><div>{{ detail.destination || '—' }}</div></div>
            </template>
            <div class="ui-kv">
              <label>涉及节数</label>
              <div>
                {{ detail.periodCount == null ? '—' : detail.periodCount }}
                <el-tag v-if="detail.scheduleMissing === 1" type="warning" size="small" style="margin-left:6px">课表未导入</el-tag>
              </div>
            </div>
          </div>
        </section>

        <section class="drawer-section">
          <h4 class="drawer-section-title">请假理由</h4>
          <p class="reason-block">{{ detail.reason || '—' }}</p>
        </section>

        <section class="drawer-section">
          <div class="section-head">
            <h4 class="drawer-section-title">证明材料</h4>
            <el-upload
              v-if="canAddAttachment"
              :auto-upload="false"
              :show-file-list="false"
              accept=".pdf,.jpg,.jpeg,.png"
              :on-change="onPickFile"
            >
              <el-button size="small" plain><el-icon><Plus /></el-icon>补充材料</el-button>
            </el-upload>
          </div>

          <div v-if="attachments.length" class="att-list">
            <div v-for="a in attachments" :key="a.id" class="att-item">
              <span class="att-icon"><el-icon><Document /></el-icon></span>
              <span class="att-name">{{ a.fileName }}</span>
              <el-tag v-if="a.isMedical" size="small" type="danger">医疗</el-tag>
              <el-button link type="primary" @click="onPreview(a)">预览</el-button>
              <el-button link type="primary" @click="onDownload(a)">下载</el-button>
            </div>
          </div>
          <p v-else class="ui-empty-line">暂无附件{{ canAddAttachment ? '，可点击右上角补充' : '' }}</p>
        </section>

        <section class="drawer-section">
          <h4 class="drawer-section-title">审批进度</h4>
          <StepTimeline v-if="steps.length" :steps="steps" :current-round="detail.roundNo"
                        :finished="['REJECTED', 'REVOKED', 'COMPLETED', 'ARCHIVED'].includes(detail.status)" />
          <p v-else class="ui-empty-line">暂无审批记录</p>
        </section>
      </div>
    </template>
    <EmptyState v-else-if="detailError" icon="WarningFilled" title="详情加载失败" :desc="detailError">
      <el-button type="primary" plain @click="openDetail({ id: detailId })">重试</el-button>
    </EmptyState>
    <el-skeleton v-else :rows="6" animated />

    <template #footer>
      <footer class="drawer-foot">
        <el-button @click="drawer = false">关闭</el-button>
        <div class="foot-actions">
          <el-button v-if="detail?.status === 'RETURNED'" type="primary" @click="onResubmit(detail)">修改申请</el-button>
          <el-button v-if="detail && canRenew(detail)" @click="onRenew(detail)">续假</el-button>
          <el-button v-if="detail && canRevoke(detail)" type="warning" plain @click="onRevoke(detail)">撤销</el-button>
          <el-button v-if="detail && canCheckIn(detail)" type="primary" @click="onCheckIn(detail)">确认返校</el-button>
        </div>
      </footer>
    </template>
  </el-drawer>

  <el-dialog v-model="checkInDialog" title="确认返校" width="460px">
    <el-form label-position="top">
      <el-form-item label="返校时间">
        <el-date-picker v-model="checkInForm.actualReturnTime" type="datetime"
          placeholder="选择实际返校时间" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" />
      </el-form-item>
      <el-form-item label="补充说明">
        <el-input v-model="checkInForm.note" type="textarea" :rows="3" maxlength="500" placeholder="选填" />
      </el-form-item>
    </el-form>
    <p class="dialog-tip">提交后由辅导员核验，核验通过状态才会变成「已销假」。</p>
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
import { computed, reactive, ref, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { myRequests, requestDetail, requestSteps, revokeRequest, checkInRequest,
  listAttachments, uploadAttachment, fetchAttachmentBlob, previewAttachmentBlob, listTypes } from '../api/leave'
import { fmtTime, nowInput, roleLabel } from '../utils/format'
import { REQUEST_STATUS, requestStatusLabel as statusLabel } from '../utils/leaveStatus'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'
import { saveBlob } from '../utils/download'
import PageHeader from '../components/PageHeader.vue'
import StatusTag from '../components/StatusTag.vue'
import RequestNo from '../components/RequestNo.vue'
import EmptyState from '../components/EmptyState.vue'
import StepTimeline from '../components/StepTimeline.vue'

const router = useRouter()
const route = useRoute()
const list = ref([])
const loading = ref(false)
const error = ref(false)
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const typeFilter = ref('')
const statusFilter = ref('')

/** 假别选项来自全量假别字典，避免按状态筛选后当前页缺选项。 */
const typeOptions = ref([])
const statusOptions = Object.entries(REQUEST_STATUS).map(([value, v]) => ({ value, label: v.label }))

/** 常用状态放在分段控件里一步切换，长尾状态仍在「状态」下拉里。 */
const statusChips = [
  { value: '', label: '全部' },
  { value: 'PENDING', label: '审批中' },
  { value: 'APPROVED', label: '已批准' },
  { value: 'RETURNED', label: '退回补充' }
]

function pickStatus(value) {
  statusFilter.value = value
  onFilterChange()
}

/** 筛选已下推到服务端，列表即服务端过滤结果。 */
const filteredList = computed(() => list.value)

/** 是否处于筛选状态：用于区分“本来就没有记录”和“当前筛选没有结果”。 */
const hasFilter = computed(() => Boolean(statusFilter.value || typeFilter.value))

/** 空态里回显当前筛选条件，避免学生以为记录丢失。 */
const filterHint = computed(() => {
  const parts = []
  if (statusFilter.value) {
    parts.push(`状态「${statusOptions.find((s) => s.value === statusFilter.value)?.label || statusFilter.value}」`)
  }
  if (typeFilter.value) parts.push(`假别「${typeFilter.value}」`)
  return parts.length ? `当前筛选：${parts.join('，')}。可切换上方状态或清除筛选查看全部记录。` : '可清除筛选查看全部记录。'
})

/** 清空筛选条件并回到第一页重新拉取。 */
function resetFilters() {
  typeFilter.value = ''
  statusFilter.value = ''
  page.value = 1
  load()
}

/** 筛选条件变化：回到第一页并按新条件查询。 */
function onFilterChange() {
  page.value = 1
  load()
}

const drawer = ref(false)
const detail = ref(null)
const detailError = ref('')
const detailId = ref(null)
let detailSeq = 0
let loadSeq = 0
const steps = ref([])
const attachments = ref([])
const checkInDialog = ref(false)
const checkInSubmitting = ref(false)
const checkInRow = ref(null)
const checkInForm = reactive({ actualReturnTime: '', note: '' })
const preview = reactive({ visible: false, url: '', mime: '', name: '' })

function slotText(row) { return formatLeaveRange(row) }

/** 当前环节：按申请状态给学生可读文案，避免非审批中一律显示“—”。 */
function stageText(row) {
  switch (row.status) {
    case 'PENDING': return roleLabel(row.currentApproverRoleCode)
    case 'RETURNED': return '待补充材料'
    case 'APPROVED':
    case 'ON_LEAVE':
      if (row.checkInStatus === 'WAITING_COUNSELOR') return '待核验'
      if (row.checkInStatus === 'FOLLOW_UP') return '待跟进'
      return row.offCampus === 'YES' ? '待销假' : '无需销假'
    case 'REJECTED':
    case 'REVOKED': return '流程已结束'
    case 'COMPLETED': return '已完成'
    case 'ARCHIVED': return '已归档'
    default: return statusLabel(row.status)
  }
}


async function load() {
  const seq = ++loadSeq
  loading.value = true
  error.value = false
  try {
    const res = await myRequests({
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value || undefined,
      typeName: typeFilter.value || undefined
    })
    if (seq !== loadSeq) return
    list.value = res.data?.items || []
    total.value = res.data?.total || 0
    const lastPage = Math.max(1, Math.ceil(total.value / pageSize.value))
    if (page.value > lastPage) { page.value = lastPage; return load() }
  } catch {
    if (seq === loadSeq) { list.value = []; error.value = true }
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function onPage(p) {
  page.value = p
  load()
}

async function loadTypes() {
  try {
    const res = await listTypes()
    typeOptions.value = (res.data || []).map((t) => t.name)
  } catch (e) {
    typeOptions.value = []
  }
}

watch(() => route.query.status, (value) => {
  if (route.path !== '/my') return
  statusFilter.value = statusOptions.some((s) => s.value === value) ? value : ''
  onFilterChange()
}, { immediate: true })
watch(() => route.query.id, (value) => {
  if (route.path !== '/my') return
  if (typeof value === 'string' && /^[1-9]\d*$/.test(value)) openDetail({ id: value })
  else drawer.value = false
}, { immediate: true })
onMounted(loadTypes)

const canRevoke = (r) => ['PENDING', 'APPROVED'].includes(r.status) && !started(r)
const canCheckIn = (r) => r.offCampus === 'YES' && ['APPROVED', 'ON_LEAVE'].includes(r.status) && started(r) && !r.checkInStatus
const canRenew = (r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)
const hasActions = (r) => r.status === 'RETURNED' || canRenew(r) || canCheckIn(r) || canRevoke(r)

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

/** 表格“更多”菜单统一分发。 */
function onRowCommand(cmd, row) {
  if (cmd === 'resubmit') onResubmit(row)
  else if (cmd === 'renew') onRenew(row)
  else if (cmd === 'checkin') onCheckIn(row)
  else if (cmd === 'revoke') onRevoke(row)
}

async function openDetail(row) {
  const seq = ++detailSeq
  detailId.value = row.id
  drawer.value = true
  detail.value = null
  detailError.value = ''
  steps.value = []
  attachments.value = []
  try {
    const d = await requestDetail(row.id)
    if (seq !== detailSeq) return
    detail.value = d.data
    const [s, a] = await Promise.allSettled([requestSteps(row.id), listAttachments(row.id)])
    if (seq !== detailSeq) return
    steps.value = s.value?.data || []
    attachments.value = a.value?.data || []
  } catch (e) {
    if (seq === detailSeq) detailError.value = e.message || '申请详情加载失败'
  }
}

function onDetailClosed() {
  ++detailSeq
  if (route.path !== '/my' || !route.query.id) return
  const { id, ...query } = route.query
  router.replace({ query })
}

/** 只有本人、且申请未终结时可以补充材料。 */
const canAddAttachment = computed(
  () => !!detail.value && ['PENDING', 'APPROVED', 'ON_LEAVE', 'RETURNED'].includes(detail.value.status)
)

/** 详情顶部状态提示条：把“现在该做什么”说清楚，而不是只给一个状态词。 */
const banner = computed(() => {
  const d = detail.value
  if (!d) return null
  if (d.status === 'PENDING') {
    return {
      tone: 'brand',
      icon: 'Clock',
      title: `审批中 · 当前在${roleLabel(d.currentApproverRoleCode) || '审批'}环节`,
      desc: '审批通过或需要补充材料时会通过站内通知提醒你。'
    }
  }
  if (d.status === 'RETURNED') {
    return {
      tone: 'violet',
      icon: 'DocumentDelete',
      title: '申请被退回补充',
      desc: d.rejectReason || '请根据审批意见修改后重新提交。'
    }
  }
  if (d.status === 'REJECTED') {
    return { tone: 'danger', icon: 'CircleClose', title: '申请已被驳回', desc: d.rejectReason || '如有疑问请联系审批人。' }
  }
  if (d.status === 'APPROVED' || d.status === 'ON_LEAVE') {
    if (d.checkInStatus === 'WAITING_COUNSELOR') return { tone: 'brand', icon: 'Clock', title: '已确认返校，待辅导员核验' }
    if (d.checkInStatus === 'FOLLOW_UP') return { tone: 'violet', icon: 'Clock', title: '销假待跟进' }
    return {
      tone: 'success',
      icon: 'CircleCheck',
      title: d.status === 'ON_LEAVE' ? '假期中' : '申请已批准',
      desc: d.offCampus === 'YES' ? '返校后请确认返校时间。' : '不离校，无需确认返校。'
    }
  }
  if (d.status === 'COMPLETED') {
    return { tone: 'success', icon: 'Finished', title: d.offCampus === 'YES' ? '已完成销假' : '请假已结束' }
  }
  if (d.status === 'ARCHIVED') {
    return { tone: 'neutral', icon: 'Finished', title: '申请已归档' }
  }
  if (d.status === 'REVOKED') {
    return { tone: 'neutral', icon: 'CircleClose', title: '申请已撤销', desc: '如需请假，请重新提交申请。' }
  }
  return null
})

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
  drawer.value = false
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
  if (checkInSubmitting.value || !checkInRow.value) return
  if (!checkInForm.actualReturnTime) {
    ElMessage.warning('请选择返校时间')
    return
  }
  checkInSubmitting.value = true
  const id = checkInRow.value.id
  try {
    await checkInRequest(id, {
      actualReturnTime: checkInForm.actualReturnTime,
      note: checkInForm.note
    })
    ElMessage.success('已提交，等待辅导员核验')
    checkInDialog.value = false
    if (drawer.value && String(detailId.value) === String(id)) openDetail({ id })
    load()
    window.dispatchEvent(new Event('badge:refresh'))
  } catch { /* 请求层已提示失败，保留输入。 */ }
  finally {
    checkInSubmitting.value = false
  }
}
</script>

<style scoped>
.list-card { overflow: hidden; }
.filter { width: 140px; }
.segmented { flex-wrap: wrap; }

.cell-main { line-height: 1.45; }
.stage { font-size: 13.5px; color: var(--ink-600); }
.more-btn { margin-left: 6px; }
.more-btn .el-icon { margin-left: 2px; font-size: 12px; }

/* ---------- 详情抽屉 ---------- */
.detail-drawer :deep(.el-drawer__body) { padding: 0; display: flex; flex-direction: column; min-height: 0; overflow: hidden; }

.drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 18px 22px 16px;
  border-bottom: 1px solid var(--line-light);
  background: var(--surface);
  flex: none;
}
.drawer-eyebrow { font-size: 12px; font-weight: 600; color: var(--brand-600); letter-spacing: .06em; }
.drawer-title { margin: 3px 0 6px; font-size: 19px; font-weight: 650; color: var(--ink-900); }
.drawer-close {
  width: 30px;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface);
  color: var(--ink-500);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}
.drawer-close:hover { background: var(--bg-hover); color: var(--ink-900); }

.drawer-scroll { flex: 1; overflow-y: auto; padding: 20px 24px 28px; }

.status-banner {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  margin-bottom: 20px;
  font-size: 13px;
}
.status-banner .el-icon { font-size: 17px; margin-top: 1px; flex: none; }
.status-banner b { display: block; font-weight: 600; }
.status-banner p { margin: 3px 0 0; font-size: 13px; opacity: .85; line-height: 1.6; }
.banner-brand { background: var(--brand-50); color: var(--brand-700); }
.banner-success { background: var(--success-soft); color: #087a54; }
.banner-warning { background: var(--warning-soft); color: #95600c; }
.banner-danger { background: var(--danger-soft); color: #a6231a; }
.banner-violet { background: var(--violet-soft); color: #5333c9; }
.banner-neutral { background: var(--info-soft); color: var(--ink-600); }

.drawer-section { margin-bottom: 24px; }
.drawer-section:last-child { margin-bottom: 0; }
.drawer-section-title { margin: 0 0 12px; font-size: 13px; font-weight: 600; color: var(--ink-900); }
.section-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.section-head .drawer-section-title { margin: 0; }

.reason-block {
  margin: 0;
  padding: 12px 14px;
  background: var(--bg-subtle);
  border-radius: 8px;
  font-size: 13px;
  color: var(--ink-700);
  line-height: 1.75;
  white-space: pre-wrap;
}

.att-list { display: flex; flex-direction: column; gap: 6px; }
.att-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 12px;
  border: 1px solid var(--line-light);
  border-radius: 8px;
  font-size: 13px;
}
.att-icon { color: var(--brand-500); font-size: 15px; }
.att-name { flex: 1; min-width: 0; word-break: break-all; color: var(--ink-700); }

.ui-empty-line { margin: 0; font-size: 13px; color: var(--ink-400); }

.drawer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 0;
  border-top: none;
  background: var(--surface);
}
.foot-actions { display: flex; gap: 8px; }

.dialog-tip { margin: 0; font-size: 13px; color: var(--ink-500); }

.preview-frame { width: 100%; height: 60vh; border: 0; }
.preview-image { max-width: 100%; max-height: 60vh; display: block; margin: 0 auto; }

.col-hide-md { }

/* 移动端卡片列表 */
.mobile-cards { display: none; }

.mobile-card {
  padding: 13px 14px;
  border-bottom: 1px solid var(--line-light);
  background: var(--surface);
  cursor: pointer;
  transition: background var(--dur) var(--ease);
}
.mobile-card:active { background: var(--bg-hover); }
.mc-head { display: flex; align-items: center; gap: 8px; }
.mc-type { font-size: 14px; font-weight: 600; color: var(--ink-900); }
.mc-days { margin-left: auto; font-size: 13px; color: var(--ink-500); }
.mc-time { margin-top: 8px; font-size: 13px; color: var(--ink-600); line-height: 1.5; }
.mc-foot { display: flex; align-items: center; justify-content: space-between; margin-top: 10px; }
.mc-more { display: inline-flex; align-items: center; gap: 2px; font-size: 13px; color: var(--brand-600); }

@media (max-width: 720px) {
  .desktop-table { display: none; }
  .mobile-cards {
    display: flex;
    flex-direction: column;
  }
}

@media (max-width: 900px) {
  :deep(.col-hide-md) { display: none; }
  .ui-toolbar { gap: 8px; }
  .filter { width: 132px; }
  .list-count { display: none; }
}
</style>
