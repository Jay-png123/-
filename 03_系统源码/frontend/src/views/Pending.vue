<template>
  <div class="board">
    <div class="filterbar">
      <el-select v-model="typeFilter" placeholder="全部假别" clearable class="filter">
        <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
      </el-select>
      <el-select v-model="classFilter" placeholder="全部班级" clearable class="filter is-wide">
        <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
      </el-select>
      <!--
        日期维度用"最近一周 / 最近一个月"这类相对区间，而不是让老师自己拖日历：
        待办是每天都要刷的清单，绝大多数时候只关心"这两天/这周的"，拖两次日历反而更慢。
      -->
      <el-radio-group v-model="dateScope" size="default" class="date-scope" aria-label="按请假日期快速筛选">
        <el-radio-button value="ALL">全部</el-radio-button>
        <el-radio-button value="WEEK">最近一周</el-radio-button>
        <el-radio-button value="MONTH">最近一个月</el-radio-button>
      </el-radio-group>
      <el-button v-if="typeFilter || classFilter || dateScope !== 'ALL'" link @click="resetFilters">
        <el-icon><RefreshLeft /></el-icon>清除筛选
      </el-button>
      <div class="filterbar__spacer" />
      <span class="filterbar__count">待处理 <b>{{ filteredList.length }}</b> 件</span>
    </div>

    <div class="compact-records" v-loading="loading">
      <article v-for="row in pagedList" :key="row.id" class="compact-record">
        <div class="compact-record__line"><b>{{ row.studentName }}</b><StatusTag :status="row.status" /></div>
        <p>{{ row.className }} · {{ row.typeName }} · {{ formatDays(row) }}</p>
        <div class="compact-record__line"><span>{{ slotText(row) }}</span><el-button type="primary" plain @click="openDetail(row)">去审批</el-button></div>
      </article>
      <EmptyState v-if="!loading && !pagedList.length" :title="error ? '列表加载失败' : hasFilters ? '没有符合条件的待办' : '暂无审批待办'">
        <el-button v-if="error" @click="load">重试</el-button>
        <el-button v-else-if="hasFilters" @click="resetFilters">清除筛选</el-button>
      </EmptyState>
    </div>
    <el-table class="wide-records" :data="pagedList" v-loading="loading" @row-dblclick="openDetail">
      <template #empty>
        <div v-if="error" class="ui-empty">
          <div class="ui-empty__icon"><el-icon><WarningFilled /></el-icon></div>
          <div class="ui-empty__title">列表加载失败</div>
          <p class="ui-empty__desc">网络或服务异常，请稍后重试。</p>
          <el-button type="primary" plain @click="load">重新加载</el-button>
        </div>
        <EmptyState v-else-if="!loading" icon="CircleCheck" :title="hasFilters ? '没有符合条件的待办' : '暂无审批待办'">
          <el-button v-if="hasFilters" @click="resetFilters">清除筛选</el-button>
        </EmptyState>
      </template>

      <el-table-column label="申请人" min-width="170">
        <template #default="{ row }">
          <div class="applicant-cell">
            <el-avatar :size="30" class="mini-avatar">{{ (row.studentName || '?').slice(0, 1) }}</el-avatar>
            <div>
              <div class="applicant-name">{{ row.studentName || '—' }}</div>
              <div class="applicant-class">{{ row.className || '—' }}</div>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="typeName" label="假别" width="84" />
      <el-table-column label="请假时间" min-width="230">
        <template #default="{ row }">{{ slotText(row) }}</template>
      </el-table-column>
      <el-table-column label="时长" width="80">
        <template #default="{ row }"><span class="tabular">{{ formatDays(row) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="108">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="right">
        <template #default="{ row }">
          <el-button type="primary" plain size="small" @click="openDetail(row)">去审批</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination v-if="filteredList.length > pageSize" layout="total, prev, pager, next"
                   :total="filteredList.length" :page-size="pageSize" :current-page="page"
                   @current-change="onPage" />
  </div>

  <!-- 审批抽屉：左内容 + 右流程，底部固定审批区 -->
  <el-drawer v-model="drawer" :with-header="false" size="720px" class="approval-drawer" aria-label="申请详情"
             :close-on-click-modal="!actingAction" :close-on-press-escape="!actingAction" @close="onDetailClosed">
    <template v-if="detail">
      <header class="approval-head">
        <el-avatar :size="42" class="head-avatar">{{ (detail.studentName || '?').slice(0, 1) }}</el-avatar>
        <div class="head-main">
          <div class="head-name">
            {{ detail.studentName }}
            <span class="head-class">{{ detail.className }}</span>
          </div>
          <div class="head-meta">
            {{ detail.typeName }} · {{ formatDays(detail) }} · <RequestNo :value="detail.requestNo" />
          </div>
        </div>
        <button class="head-close" type="button" aria-label="关闭" :disabled="!!actingAction" @click="drawer = false">
          <el-icon><Close /></el-icon>
        </button>
      </header>

      <div class="approval-body">
        <div class="stage-banner">
          <span class="stage-icon"><el-icon><Clock /></el-icon></span>
          <div>
            <b v-if="detail.canApprove">待你审批<span v-if="currentRoundSteps.length"> · 第 {{ currentIndex }} 级 / 共 {{ currentRoundSteps.length }} 级</span></b>
            <StatusTag v-else :status="detail.status" />
          </div>
        </div>

        <section class="block">
          <h4 class="block-title">申请信息</h4>
          <div class="ui-info-grid">
            <div class="ui-kv span-2"><label>请假时间</label><div>{{ slotText(detail) }}</div></div>
            <div class="ui-kv"><label>请假时长</label><div>{{ formatDays(detail) }}</div></div>
            <div class="ui-kv"><label>是否离校</label><div>{{ detail.offCampus === 'YES' ? '离校' : '不离校' }}</div></div>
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
            <div class="ui-kv"><label>申请轮次</label><div>第 {{ detail.roundNo }} 轮</div></div>
          </div>
        </section>

        <section class="block">
          <h4 class="block-title">请假理由</h4>
          <p class="reason-block">{{ detail.reason || '本级不可见' }}</p>
          <p v-if="similar?.total === 0" class="empty-line similar-empty" role="status">
            相似申请提示：暂无达到 {{ Math.round(similar.threshold * 100) }}% 阈值的记录可展示。
          </p>
        </section>

        <section v-if="similarLoading || similar?.total" class="block">
          <h4 class="block-title">相似申请提示</h4>
          <template v-if="similarLoading">
            <el-skeleton :rows="2" animated />
          </template>
          <template v-else-if="similar?.total">
              <el-alert type="warning" :closable="false" show-icon class="similar-warn"
                        :title="`发现 ${similar.total} 条高度相似的历史申请（阈值 ${Math.round(similar.threshold * 100)}%）`"
                        description="相似不等于抄袭判定，可能是复用上次的真实理由，请结合请假频次与材料综合判断。" />
              <div class="similar-list">
                <div v-for="s in similar.items" :key="s.requestId" class="similar-item">
                  <el-tag :type="s.scope === 'OWN' ? 'warning' : 'danger'" size="small" class="similar-scope">
                    {{ s.scope === 'OWN' ? '本人历史' : '同班同学' }}
                  </el-tag>
                  <RequestNo :value="s.requestNo" />
                  <span class="similar-type">{{ s.typeName }}</span>
                  <span class="similar-time">{{ fmtTime(s.startTime) }} ~ {{ fmtTime(s.endTime) }}</span>
                  <span class="similar-score">{{ Math.round(s.similarity * 100) }}%</span>
                </div>
              </div>
          </template>
        </section>

        <section class="block">
          <h4 class="block-title">证明材料</h4>
          <div v-if="attachments.length" class="att-list">
            <div v-for="a in attachments" :key="a.id" class="att-item">
              <span class="att-icon"><el-icon><Document /></el-icon></span>
              <span class="att-name">{{ a.fileName }}</span>
              <el-tag v-if="a.isMedical" size="small" type="danger">医疗</el-tag>
              <el-button link type="primary" @click="onPreview(a)">预览</el-button>
              <el-button link type="primary" @click="onDownload(a)">下载</el-button>
            </div>
          </div>
          <p v-else class="empty-line">该申请未上传证明材料</p>
        </section>

        <section class="block">
          <h4 class="block-title">审批流程</h4>
          <StepTimeline v-if="steps.length" :steps="steps" :current-round="detail.roundNo" />
          <p v-else class="empty-line">暂无审批流程记录</p>
        </section>
      </div>
    </template>

    <div v-else class="drawer-loading">
      <EmptyState v-if="detailError" icon="WarningFilled" title="详情加载失败" :desc="detailError">
        <el-button @click="openDetail({ id: currentId })">重试</el-button>
        <el-button @click="drawer = false">关闭</el-button>
      </EmptyState>
      <el-skeleton v-else :rows="8" animated />
    </div>

    <template #footer>
      <footer v-if="detail?.canApprove" class="approval-foot">
        <div v-if="!selectedAction" class="foot-actions">
          <el-button type="danger" plain @click="selectedAction = 'REJECT'">驳回</el-button>
          <el-button type="warning" plain @click="selectedAction = 'RETURN'">退回补充</el-button>
          <el-button type="primary" @click="selectedAction = 'APPROVE'">通过本级</el-button>
        </div>
        <el-form v-else label-position="top" :disabled="!!actingAction" @submit.prevent="onApprove">
          <el-form-item v-if="selectedAction === 'RETURN' && returnTargets.length" label="退回到">
            <el-select v-model="returnTarget" style="width:100%">
              <el-option label="发起人（全部重审）" :value="0" />
              <el-option v-for="t in returnTargets" :key="t.stepNo" :label="`第 ${t.stepNo} 级 · ${roleLabel(t.approverRoleCodeSnapshot)}`" :value="Number(t.stepNo)" />
            </el-select>
          </el-form-item>
          <el-form-item label="审批意见" :required="selectedAction !== 'APPROVE'">
            <el-input v-model="comment" type="textarea" :rows="2" maxlength="500" resize="none"
                      :placeholder="selectedAction === 'APPROVE' ? '选填' : '请写明理由'" />
          </el-form-item>
          <div class="foot-actions">
            <el-button :disabled="!!actingAction" @click="selectedAction = ''">取消</el-button>
            <el-button :type="actionTypes[selectedAction]" :loading="!!actingAction" native-type="submit">确认{{ actionLabels[selectedAction] }}</el-button>
          </div>
          <!-- 动作后果写在按钮旁边：驳回是终态、退回可再生效、通过进入下一级 -->
          <p class="action-tip" :class="`is-${selectedAction.toLowerCase()}`">
            <el-icon><InfoFilled /></el-icon>
            <span v-if="selectedAction === 'REJECT'">驳回是终态：申请立即结束，学生不能再次提交，需要重新发起申请。</span>
            <span v-else-if="selectedAction === 'RETURN'">
              退回补充：学生修改后可重新提交；{{ returnTarget > 0 ? `重提后从第 ${returnTarget} 级继续审批` : '重提后从第 1 级重新审批' }}。
            </span>
            <span v-else>通过本级：{{ isLastStep ? lastStepHint : '转入下一级审批人。' }}</span>
          </p>
        </el-form>
      </footer>
    </template>
  </el-drawer>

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
import { ref, computed, onMounted, reactive, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pendingRequests, requestDetail, requestSteps, approveRequest,
  listAttachments, fetchAttachmentBlob, previewAttachmentBlob, similarRequests } from '../api/leave'
import { fmtTime, roleLabel } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'
import { saveBlob } from '../utils/download'
import StatusTag from '../components/StatusTag.vue'
import RequestNo from '../components/RequestNo.vue'
import EmptyState from '../components/EmptyState.vue'
import StepTimeline from '../components/StepTimeline.vue'

const route = useRoute()
const router = useRouter()
const list = ref([])
const loading = ref(false)
const error = ref(false)
const typeFilter = ref('')
const classFilter = ref('')
/** 相对时间范围：ALL 全部 / WEEK 最近一周 / MONTH 最近一个月（按请假日期是否与区间相交判断）。 */
const dateScope = ref('ALL')
const hasFilters = computed(() => !!(typeFilter.value || classFilter.value || dateScope.value !== 'ALL'))
const page = ref(1)
const pageSize = ref(15)

const typeOptions = computed(() => [...new Set(list.value.map((r) => r.typeName).filter(Boolean))])
const classOptions = computed(() => [...new Set(list.value.map((r) => r.className).filter(Boolean))])

/** 相对区间右端为今天，左端回退 6 天（含今天共 7 天）或 29 天（含今天共 30 天）。 */
function scopeWindow(scope) {
  if (scope === 'ALL') return null
  const end = new Date()
  const start = new Date()
  start.setDate(start.getDate() - (scope === 'WEEK' ? 6 : 29))
  const key = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return [key(start), key(end)]
}

/** 纯前端本地筛选：假别、班级、请假日期区间；后端待办一次性返回，无需改接口。 */
const filteredList = computed(() => list.value.filter((r) => {
  if (typeFilter.value && r.typeName !== typeFilter.value) return false
  if (classFilter.value && r.className !== classFilter.value) return false
  const win = scopeWindow(dateScope.value)
  if (win) {
    const start = r.startTime?.slice(0, 10) || r.leaveDate
    const end = r.endTime?.slice(0, 10) || start
    if (!start || end < win[0] || start > win[1]) return false
  }
  return true
}))
/** 清空全部本地筛选条件（纯前端过滤，无需重新拉取）。 */
function resetFilters() {
  typeFilter.value = ''
  classFilter.value = ''
  dateScope.value = 'ALL'
  page.value = 1
}

/** 待办为全量返回后在前端切片分页；筛选结果变化时回到第 1 页。 */
const pagedList = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return filteredList.value.slice(start, start + pageSize.value)
})

function onPage(p) {
  page.value = p
}

watch([typeFilter, classFilter, dateScope], () => { page.value = 1 })

const steps = ref([])
const attachments = ref([])
const drawer = ref(false)
const detail = ref(null)
const comment = ref('')
const currentId = ref(null)
const detailError = ref('')
let detailSeq = 0
const selectedAction = ref('')
const actionLabels = { APPROVE: '通过', REJECT: '驳回', RETURN: '退回' }
const actionTypes = { APPROVE: 'primary', REJECT: 'danger', RETURN: 'warning' }
// 相似申请提示：null = 未加载；loading 中显示骨架；接口 403（非当前处理人）时保持隐藏
const similar = ref(null)
const similarLoading = ref(false)
// 分动作记录当前提交的操作，避免三个按钮共用一个 loading 互相连带禁用。
const actingAction = ref('')
// 退回并指定节点：0 = 退回发起人（全链重审）；N = 退回第 N 级（该级之前沿用上一轮）
const returnTarget = ref(0)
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

/** 可退回的目标层级：本轮已审批通过（APPROVE）或沿用上一轮（AUTO_PASS）的节点。
 *  指定节点退回后的重提轮次里，之前的层级是 AUTO_PASS 而非 APPROVE，
 *  只认 APPROVE 会漏掉它们，导致退回选择器消失。 */
const returnTargets = computed(() =>
  currentRoundSteps.value.filter(
    (s) =>
      (s.action === 'APPROVE' || s.action === 'AUTO_PASS') &&
      Number(s.stepNo) < currentIndex.value
  )
)

/** 本级是否是末级：由本轮节点数与当前层级决定，不靠"最后一条待办"猜。 */
const isLastStep = computed(() =>
  currentRoundSteps.value.length > 0 && currentIndex.value >= currentRoundSteps.value.length
)

/** 末级通过后的真实状态：超过 42 天转教务处线下办理（REFERRED），否则已批准。 */
const lastStepHint = computed(() =>
  Number(detail.value?.durationDays || 0) > 42
    ? '本级已是末级且请假超过 6 周：通过后状态变为“转教务处办理”，转线下办理，系统内没有下一步。'
    : '本级已是末级时，申请状态变为已批准。'
)

function slotText(row) { return formatLeaveRange(row) }

async function load() {
  loading.value = true
  error.value = false
  try {
    // 后端单页最多 100 条；这里按 total 逐页拉全，避免“第 21 条待办没有入口”。
    const all = []
    let page = 1
    for (;;) {
      const res = await pendingRequests({ page, pageSize: 100 })
      const items = res.data?.items || []
      const total = Number(res.data?.total || 0)
      all.push(...items)
      if (!items.length || all.length >= total || page >= 30) break
      page += 1
    }
    list.value = all
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}
onMounted(load)

// 供 ApprovalBoard 页头的“刷新”调用
defineExpose({ reload: load })

async function openDetail(row) {
  const seq = ++detailSeq
  drawer.value = true
  detail.value = null
  detailError.value = ''
  steps.value = []
  attachments.value = []
  similar.value = null
  similarLoading.value = false
  currentId.value = row.id
  selectedAction.value = ''
  comment.value = ''
  returnTarget.value = 0
  try {
    const d = await requestDetail(row.id)
    if (seq !== detailSeq) return
    detail.value = d.data
    if (d.data?.canApprove) loadSimilar(row.id, seq)
    const [s, a] = await Promise.allSettled([requestSteps(row.id), listAttachments(row.id)])
    if (seq !== detailSeq) return
    steps.value = s.value?.data || []
    attachments.value = a.value?.data || []
  } catch (e) {
    if (seq === detailSeq) detailError.value = e.response?.data?.message || e.message
  }
}

watch(() => [route.path, route.query.tab, route.query.id], ([path, tab, id]) => {
  if (path !== '/pending' || tab === 'handled') return
  if (typeof id === 'string' && /^[1-9]\d*$/.test(id)) openDetail({ id })
  else drawer.value = false
}, { immediate: true })

function onDetailClosed() {
  ++detailSeq
  if (route.path !== '/pending' || route.query.tab === 'handled' || !route.query.id) return
  const { id, ...query } = route.query
  router.replace({ query })
}

/**
 * 相似申请提示（请假原因查重）：与审批主流程并行加载、失败静默隐藏，
 * 不因查重接口异常打断审批操作。本人历史与同班同学两组结果合并后按相似度倒序。
 */
async function loadSimilar(id, seq) {
  similar.value = null
  similarLoading.value = true
  try {
    const res = await similarRequests(id)
    if (seq !== detailSeq) return
    const d = res.data || {}
    const merged = [...(d.ownItems || []), ...(d.classItems || [])]
      .sort((a, b) => (b.similarity || 0) - (a.similarity || 0))
    similar.value = { threshold: d.threshold || 0.7, items: merged, total: merged.length }
  } catch {
    if (seq === detailSeq) similar.value = null
  } finally {
    if (seq === detailSeq) similarLoading.value = false
  }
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

async function onApprove() {
  const action = selectedAction.value
  if (!action || actingAction.value || !detail.value?.canApprove) return
  if (action !== 'APPROVE' && !comment.value.trim()) {
    ElMessage.warning('请填写审批意见')
    return
  }
  // 驳回是终态：多一次确认，避免与“退回补充（可重提）”误选
  if (action === 'REJECT') {
    try {
      await ElMessageBox.confirm(
        '驳回后申请立即结束，学生不能再次提交，只能重新发起新申请。确定驳回吗？',
        '确认驳回（终态）',
        { type: 'warning', confirmButtonText: '确认驳回', cancelButtonText: '取消' }
      )
    } catch (e) {
      return
    }
  }
  actingAction.value = action
  const id = currentId.value
  const target = returnTarget.value
  try {
    await approveRequest(id, {
      action,
      comment: comment.value.trim(),
      returnTargetLevel: action === 'RETURN' ? target : undefined
    })
    ElMessage.success({ APPROVE: '本级已通过', REJECT: '已驳回', RETURN: '已退回补充' }[action])
    if (String(currentId.value) === String(id)) openDetail({ id })
    load()
    window.dispatchEvent(new Event('badge:refresh'))
  } catch (e) {
    if (String(currentId.value) === String(id) && [403, 409].includes(e.response?.status)) {
      openDetail({ id })
      load()
      window.dispatchEvent(new Event('badge:refresh'))
    }
  } finally {
    actingAction.value = ''
  }
}
</script>

<style scoped>
.board { display: flex; flex-direction: column; }

.filter { width: 140px; }
.filter.is-wide { width: 168px; }
/* 相对时间：三档分段按钮，比日历更省一眼的认知成本 */
.date-scope :deep(.el-radio-button__inner) { padding: 9px 14px; font-size: 13.5px; }

.applicant-cell { display: flex; align-items: center; gap: 10px; }
.mini-avatar { background: var(--brand-50); color: var(--brand-600); font-size: 13px; font-weight: 600; flex: none; }
.applicant-name { font-size: 14.5px; font-weight: 600; color: var(--ink-800); line-height: 1.35; }
.applicant-class { font-size: 12.5px; color: var(--ink-400); line-height: 1.35; }

/* ---------- 审批抽屉 ---------- */
.approval-drawer :deep(.el-drawer__body) { padding: 0; display: flex; flex-direction: column; min-height: 0; overflow: hidden; }

.approval-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 22px;
  border-bottom: 1px solid var(--line-light);
  background: var(--surface);
  flex: none;
}
.head-avatar { background: var(--brand-gradient); color: #fff; font-weight: 600; font-size: 16px; flex: none; }
.head-main { flex: 1; min-width: 0; }
.head-name { display: flex; align-items: baseline; gap: 8px; font-size: 16px; font-weight: 650; color: var(--ink-900); }
.head-class { font-size: 13px; font-weight: 400; color: var(--ink-500); }
.head-meta { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: 13px; color: var(--ink-500); margin-top: 3px; }
.head-close {
  width: 30px; height: 30px;
  border: 1px solid var(--line); border-radius: 8px; background: var(--surface);
  color: var(--ink-500); cursor: pointer; display: flex; align-items: center; justify-content: center; flex: none;
}
.head-close:hover { background: var(--bg-hover); color: var(--ink-900); }

.approval-body { flex: 1; overflow-y: auto; padding: 20px 24px 28px; }
.drawer-loading { padding: 24px; }

.stage-banner {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding: 13px 14px;
  border-radius: 10px;
  background: var(--brand-50);
  color: var(--brand-700);
  margin-bottom: 22px;
}
.stage-icon {
  width: 30px; height: 30px; border-radius: 8px; background: var(--surface);
  display: flex; align-items: center; justify-content: center; flex: none; color: var(--brand-600);
}
.stage-banner b { font-size: 14px; font-weight: 600; }
.stage-banner p { margin: 3px 0 0; font-size: 13px; line-height: 1.6; color: var(--ink-500); }

.block { margin-bottom: 24px; }
.block:last-child { margin-bottom: 0; }
.block-title { margin: 0 0 12px; font-size: 14px; font-weight: 600; color: var(--ink-900); }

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
.reason-tip { margin-top: 8px; border-radius: 8px; }

/* ---------- 相似申请提示 ---------- */
.similar-warn { margin-bottom: 10px; border-radius: 8px; }
.similar-list { display: flex; flex-direction: column; gap: 6px; }
.similar-item {
  display: flex; align-items: center; gap: 10px;
  padding: 9px 12px; border: 1px solid var(--line-light); border-radius: 8px; font-size: 13.5px;
}
.similar-scope { flex: none; }
.similar-type { color: var(--ink-700); flex: none; }
.similar-time { color: var(--ink-500); flex: 1; min-width: 0; }
.similar-score { color: var(--ink-900); font-weight: 650; flex: none; }
.similar-note { margin: 8px 0 0; font-size: 12.5px; color: var(--ink-400); }

.att-list { display: flex; flex-direction: column; gap: 6px; }
.att-item {
  display: flex; align-items: center; gap: 8px;
  padding: 9px 12px; border: 1px solid var(--line-light); border-radius: 8px; font-size: 13px;
}
.att-icon { color: var(--brand-500); font-size: 15px; }
.att-name { flex: 1; min-width: 0; word-break: break-all; color: var(--ink-700); }

.empty-line { margin: 0; font-size: 13px; color: var(--ink-400); }
.similar-empty { margin-top: 8px; color: var(--ink-500); }

.approval-foot {
  padding: 0;
  background: var(--surface);
}
.comment-row { display: flex; gap: 10px; align-items: flex-start; }
.comment-label { font-size: 13px; color: var(--ink-600); font-weight: 500; padding-top: 8px; flex: none; }
.comment-label.is-tip {
  cursor: help;
  border-bottom: 1px dashed var(--ink-400);
  padding-top: 8px;
}
.return-select { flex: 1; }
.comment-row :deep(.el-textarea__inner) { background: var(--bg-subtle); }
.foot-actions { display: flex; align-items: center; justify-content: flex-end; gap: 8px; margin-top: 10px; }
.foot-hint { margin-right: auto; font-size: 12.5px; color: var(--ink-400); }

/* 动作后果提示：驳回=终态、退回=可重提、通过=进入下一级 */
.action-tip {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 8px 0 0;
  padding: 8px 10px;
  border-radius: 8px;
  font-size: 12.5px;
  line-height: 1.5;
  background: var(--bg-subtle);
  color: var(--ink-600);
}
.action-tip .el-icon { margin-top: 2px; flex: none; }
.action-tip.is-reject { background: var(--danger-soft); color: var(--danger); }
.action-tip.is-return { background: var(--warning-soft); color: var(--warning); }
.action-tip.is-approve { background: var(--brand-50); color: var(--brand-700); }

.preview-frame { width: 100%; height: 60vh; border: 0; }
.preview-image { max-width: 100%; max-height: 60vh; display: block; margin: 0 auto; }

@media (max-width: 900px) {
  .date-filter { width: 100%; }
  .filter, .filter.is-wide { width: 140px; }
  .count-text { display: none; }
  .comment-row { flex-direction: column; gap: 4px; }
  .comment-label { padding-top: 0; }
  .foot-hint { display: none; }
  .foot-actions .el-button { flex: 1; margin-left: 0; }
}
@media (max-width: 760px) {
  .approval-body { padding: 16px; }
  .approval-head { padding: 12px 16px; }
  .similar-item { flex-wrap: wrap; }
}
</style>

