<template>
  <div class="page-enter">
    <!-- 返回上一级由顶栏的全局返回按钮统一提供，这里不再重复一个 -->
    <PageHeader :title="isResubmit ? '修改请假申请' : isRenew ? '续假申请' : '新建请假'" />

    <el-alert
      v-if="isResubmit"
      type="warning"
      :closable="false"
      show-icon
      title="该申请被退回补充"
      :description="resubmitTip"
      class="resubmit-tip"
    />

    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="sheet" @submit.prevent>
      <!-- ① 请假信息 -->
      <section class="panel">
        <div class="section__head">
          <h3 class="section__title"><span class="section__index">1</span>请假信息</h3>
        </div>
        <div class="section__body">
          <el-form-item label="请假类别" prop="leaveTypeId">
            <div class="type-grid" role="radiogroup" aria-label="请假类别">
              <button
                v-for="t in types"
                :key="t.id"
                type="button"
                class="type-option"
                :class="{ active: form.leaveTypeId === t.id }"
                role="radio"
                :aria-checked="form.leaveTypeId === t.id"
                @click="selectType(t.id)"
              >
                <span class="type-icon"><el-icon><component :is="typeIcon(t.name)" /></el-icon></span>
                <span class="type-name">{{ t.name }}</span>
                <span v-if="t.needAttachment" class="type-req">需材料</span>
                <el-icon v-if="form.leaveTypeId === t.id" class="type-check"><Check /></el-icon>
              </button>
            </div>
            <div v-if="needAttachment" class="field-tip">
              <el-icon><Warning /></el-icon>病假须上传校医疗所认可的县（区）级以上医院诊断证明
            </div>
          </el-form-item>

          <!-- 起止时间用三列网格：左右各占一整列，输入框宽度必然一致、标签基线必然对齐 -->
          <div class="time-row">
            <el-form-item label="开始时间" prop="startTime" class="time-cell">
              <el-date-picker
                v-model="form.startTime"
                type="datetime"
                placeholder="选择开始日期时间"
                value-format="YYYY-MM-DDTHH:mm:ss"
                format="YYYY-MM-DD HH:mm"
              />
            </el-form-item>
            <span class="time-arrow" aria-hidden="true">→</span>
            <el-form-item label="结束时间" prop="endTime" class="time-cell">
              <el-date-picker
                v-model="form.endTime"
                type="datetime"
                placeholder="选择结束日期时间"
                value-format="YYYY-MM-DDTHH:mm:ss"
                format="YYYY-MM-DD HH:mm"
              />
            </el-form-item>
          </div>

          <div class="meta-row">
            <el-tooltip v-if="dayCountText" placement="top" content="不满 24 小时计 0.5 天；满 24 小时按自然日（含首尾）计算。">
              <span class="days-badge">
                <el-icon><Clock /></el-icon>{{ dayCountText }}
              </span>
            </el-tooltip>
          </div>

          <!-- 审批链：只在这里预览一次，提交弹窗里不再重复 -->
          <div class="chain" :class="{ 'is-empty': !preview.tiers.length }">
            <span class="chain-label">审批流程</span>
            <template v-if="preview.tiers.length">
              <span v-for="(t, i) in preview.tiers" :key="i" class="chain-step">
                <span class="chain-idx">{{ i + 1 }}</span>{{ t.roleName || t.roleCode }}
              </span>
              <span v-if="preview.referral" class="chain-note">审批完成后转教务处线下办理</span>
            </template>
            <span v-else class="chain-empty">选定假别与请假时间后显示审批层级</span>
          </div>

          <div class="renew-row">
            <el-switch v-model="isRenew" active-text="这是一次续假" :disabled="isResubmit" />
            <el-select
              v-if="isRenew && !isResubmit"
              v-model="form.parentId"
              placeholder="选择要续期的请假单"
              class="renew-select"
            >
              <el-option
                v-for="r in renewable"
                :key="r.id"
                :label="`${r.requestNo}（${r.typeName} ${slotText(r)}）`"
                :value="r.id"
              />
            </el-select>
            <span v-if="isRenew && !isResubmit && !renewable.length" class="field-tip-inline">
              暂无可续期的已批准请假单
            </span>
          </div>
          <div v-if="isRenew && !isResubmit" class="field-tip">
            <el-icon><InfoFilled /></el-icon>
            续假须从原单结束时间起算，中间不要留整天及以上空档；选择原单后会自动把其结束时间填入开始时间，可再微调。
          </div>
        </div>
      </section>

      <!-- ② 离校信息 -->
      <section class="panel">
        <div class="section__head">
          <h3 class="section__title"><span class="section__index">2</span>离校信息</h3>
        </div>
        <div class="section__body">
          <el-form-item label="是否离校" prop="offCampus">
            <div class="segmented" role="radiogroup" aria-label="是否离校">
              <button type="button" class="segmented__item" :class="{ 'is-active': form.offCampus === 'NO' }"
                      role="radio" :aria-checked="form.offCampus === 'NO'" @click="form.offCampus = 'NO'">
                <el-icon><HomeFilled /></el-icon>不离校
              </button>
              <button type="button" class="segmented__item" :class="{ 'is-active': form.offCampus === 'YES' }"
                      role="radio" :aria-checked="form.offCampus === 'YES'" @click="form.offCampus = 'YES'">
                <el-icon><Van /></el-icon>离校
              </button>
            </div>
          </el-form-item>

          <transition name="view-fade">
            <el-form-item v-if="form.offCampus === 'YES'" label="外出地点" prop="destination">
              <el-input v-model="form.destination" maxlength="200" show-word-limit
                        placeholder="请填写外出地点 / 去向" />
            </el-form-item>
          </transition>
        </div>
      </section>

      <!-- ③ 事由与材料 -->
      <section class="panel">
        <div class="section__head">
          <h3 class="section__title"><span class="section__index">3</span>事由与材料</h3>
        </div>
        <div class="section__body">
          <el-form-item label="请假理由" prop="reason">
            <el-input
              v-model="form.reason"
              type="textarea"
              :rows="5"
              maxlength="500"
              show-word-limit
              resize="none"
              placeholder="请填写请假事由，例如：身体不适需就医、家中有事需回家等（演示数据请勿使用真实信息）"
            />
          </el-form-item>

          <el-form-item label="证明材料">
            <el-upload
              v-model:file-list="files"
              class="uploader"
              drag
              :auto-upload="false"
              :limit="5"
              accept=".pdf,.jpg,.jpeg,.png"
              multiple
              :on-change="onFileChange"
            >
              <div class="upload-inner">
                <el-icon class="upload-icon"><UploadFilled /></el-icon>
                <div class="upload-text">拖拽文件到此处，或 <em>点击选择</em></div>
                <div class="upload-hint">支持 PDF / JPG / PNG，单个不超过 10MB，最多 5 个</div>
              </div>
            </el-upload>
          </el-form-item>
        </div>
      </section>

      <!-- 唯一提交区：进度 + 操作，页头按钮与这里共用同一动作 -->
      <footer class="sheet-foot">
        <div class="foot-meta">
          <span class="progress-text">已填 <b>{{ progress.filled }}/{{ progress.total }}</b></span>
          <span class="foot-dot">·</span>
          <span>{{ dayCountText || '时长待选' }}</span>
        </div>
        <div class="foot-actions">
          <el-button @click="cancel">取消</el-button>
          <el-button type="primary" :loading="loading" @click="onSubmit">提交申请</el-button>
        </div>
      </footer>
    </el-form>

    <!-- 提交前复核：全流程唯一一次信息汇总 -->
    <el-dialog v-model="confirmVisible" title="确认提交请假申请" width="520px">
      <el-alert type="info" :closable="false" show-icon class="confirm-alert"
                title="请确认以下信息无误，提交后将进入审批流程。" />
      <!-- 超过 6 周的单据不会被拦下，但审批完成后不会在系统内变成"已批准"，必须提前说清楚 -->
      <el-alert v-if="preview.referral" type="warning" :closable="false" show-icon class="confirm-alert"
                title="超过 6 周：审批完成后转教务处线下办理"
                description="四级审批照常进行，末级通过后状态为“转教务处办理”，系统内不再有下一步（不产生续假、销假）。" />
      <div class="ui-info-grid confirm-grid">
        <div class="ui-kv"><label>申请人</label><div>{{ user?.realName || '—' }}<span class="muted"> · {{ user?.studentNo || '—' }}</span></div></div>
        <div class="ui-kv"><label>假别</label><div>{{ confirmTypeName }}</div></div>
        <div class="ui-kv span-2"><label>请假时间</label><div>{{ confirmRangeText }}</div></div>
        <div class="ui-kv"><label>时长</label><div>{{ dayCountText || '—' }}</div></div>
        <div class="ui-kv"><label>是否离校</label><div>{{ form.offCampus === 'YES' ? (form.destination || '离校') : '不离校' }}</div></div>
        <div class="ui-kv"><label>证明材料</label><div>{{ files.length }} 个</div></div>
        <div class="ui-kv">
          <label>审批层级</label>
          <div>{{ preview.tiers.length ? preview.tiers.map((t) => t.roleName || t.roleCode).join(' → ') : '提交后自动匹配' }}</div>
        </div>
        <div class="ui-kv span-2"><label>请假理由</label><div class="reason-text">{{ form.reason || '—' }}</div></div>
      </div>
      <template #footer>
        <el-button @click="confirmVisible = false">返回修改</el-button>
        <el-button type="primary" :loading="loading" @click="doSubmit">确认提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listTypes, myRequests, submitRequest, resubmitRequest, requestDetail, requestSteps, uploadAttachment, routePreview } from '../api/leave'
import { getProfile } from '../api/profile'
import { useUserStore } from '../store/user'
import { fmtMinute } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import PageHeader from '../components/PageHeader.vue'

const router = useRouter()
const route = useRoute()
/** 带 resubmit=<申请ID> 进入时，页面处于“退回后修改重提”模式。 */
const resubmitId = route.query.resubmit ? Number(route.query.resubmit) : null
const isResubmit = computed(() => !!resubmitId)
/** 带 renew=<申请ID> 进入时，页面处于“发起续假”模式。 */
const renewId = route.query.renew ? Number(route.query.renew) : null
const store = useUserStore()
/** 实时资料（/api/profile）覆盖登录快照；拉取前以 store 快照兜底，避免首屏闪空。 */
const profile = ref({})
const user = computed(() => ({ ...(store.user || {}), ...profile.value }))

const types = ref([])
const mine = ref([])
const isRenew = ref(false)
const loading = ref(false)
const form = reactive({
  leaveTypeId: null,
  startTime: '',
  endTime: '',
  offCampus: 'NO',
  destination: '',
  reason: '',
  parentId: null
})
/** 待上传的证明材料（先提交申请拿到 ID，再逐个上传到该申请）。 */
const files = ref([])
const formRef = ref(null)

/** 表单校验规则：必填项由 Element Plus 渲染红星并做字段级高亮。 */
const rules = {
  leaveTypeId: [{ required: true, message: '请选择请假类别', trigger: 'change' }],
  startTime: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  endTime: [{ required: true, message: '请选择结束时间', trigger: 'change' }],
  offCampus: [{ required: true, message: '请选择是否离校', trigger: 'change' }],
  destination: [{ required: true, message: '请填写外出地点', trigger: 'blur' }],
  reason: [{ required: true, message: '请填写请假理由', trigger: 'blur' }]
}

/** 假别图标：按名称匹配，未知假别回落到通用图标。 */
function typeIcon(name) {
  const n = String(name || '')
  if (n.includes('病')) return 'FirstAidKit'
  if (n.includes('事')) return 'ChatLineSquare'
  if (n.includes('公')) return 'OfficeBuilding'
  if (n.includes('丧')) return 'Umbrella'
  return 'MoreFilled'
}

/** 一天的分钟数：跨度满 24:00:00 按自然日，否则计半天（与后端口径一致）。 */
const DAY_MS = 86_400_000

/** 天数：<24h 计 0.5 天；≥24h 按自然日含首尾计算。 */
const dayCount = computed(() => {
  // LocalDateTime 没有时区；按表单墙上时间计算，不受浏览器夏令时影响。
  const start = form.startTime ? new Date(`${form.startTime}Z`) : null
  const end = form.endTime ? new Date(`${form.endTime}Z`) : null
  if (!start || !end || Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 0
  if (end <= start) return 0
  if (end - start < DAY_MS) return 0.5
  return Math.floor(end.getTime() / DAY_MS) - Math.floor(start.getTime() / DAY_MS) + 1
})

/** 时长提示文案：未选时间不显示；半天标注不满 24 小时，全天显示自然日天数。 */
const dayCountText = computed(() => {
  if (dayCount.value <= 0) return ''
  if (dayCount.value === 0.5) return '0.5 天（不满 24 小时）'
  return `共 ${dayCount.value} 天`
})

/** 提交前复核弹窗：汇总已填内容，二次确认后才真正提交。 */
const confirmVisible = ref(false)
/** 必填项完成度：离校地点仅在选择离校时计入，用于页脚「已填 X/Y」提示。 */
const progress = computed(() => {
  const items = [
    !!form.leaveTypeId,
    !!(form.startTime && form.endTime),
    !!form.offCampus,
    form.offCampus === 'YES' ? !!form.destination.trim() : true,
    !!form.reason.trim()
  ]
  return { filled: items.filter(Boolean).length, total: items.length }
})

/** 复核通过后真正提交所需的起止时刻，避免在提交时重复推导。 */
const submitDraft = reactive({ startTime: '', endTime: '' })

const confirmTypeName = computed(() => types.value.find((t) => t.id === form.leaveTypeId)?.name || '—')

const confirmRangeText = computed(() => {
  if (!form.startTime) return '—'
  const s = fmtMinute(form.startTime)
  const e = form.endTime ? fmtMinute(form.endTime) : ''
  return e ? `${s} 至 ${e}` : s
})

/** 审批链预览：按假别与天数返回将经过的层级（只读，不写库）。 */
const preview = ref({ tiers: [], referral: false })
let previewSeq = 0
async function loadPreview() {
  const seq = ++previewSeq
  preview.value = { tiers: [], referral: false }
  if (!form.leaveTypeId || dayCount.value <= 0) return
  try {
    const res = await routePreview({ leaveTypeId: form.leaveTypeId, startTime: form.startTime, endTime: form.endTime })
    if (seq !== previewSeq) return
    preview.value = res.data || { tiers: [], referral: false }
  } catch (e) {
    if (seq === previewSeq) preview.value = { tiers: [], referral: false }
  }
}
watch(() => [form.leaveTypeId, form.startTime, form.endTime], loadPreview)

/** 选择假别：点击卡片即写入，并立即触发字段校验。 */
function selectType(id) {
  form.leaveTypeId = id
  formRef.value?.validateField('leaveTypeId').catch(() => {})
}

/** 附件大小前置校验：单个文件不得超过 10MB，超限直接拦截并提示。 */
const MAX_FILE_SIZE = 10 * 1024 * 1024
function onFileChange(file) {
  if (file?.raw && file.raw.size > MAX_FILE_SIZE) {
    ElMessage.warning(`文件 ${file.name} 超过 10MB，请压缩后再上传`)
    files.value = files.value.filter((f) => f.uid !== file.uid)
    return false
  }
  return true
}
const needAttachment = computed(() => {
  const t = types.value.find((x) => x.id === form.leaveTypeId)
  return !!t?.needAttachment
})

/** 只有本人已批准/休假中的单可以续假。 */
const renewable = computed(() => mine.value.filter((r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)))

/** 退回补充时审批人写的意见：显示在修改页，学生不用回详情页猜要补什么。 */
const returnComment = ref('')
/** 退回指定层级（0/空表示从第 1 级重审）。 */
const returnTarget = ref(0)
const resubmitTip = computed(() => {
  const parts = []
  if (returnComment.value) parts.push(`退回意见：${returnComment.value.replace(/[。；;.\s]+$/, '')}`)
  // 按该单据实际的退回指令说话：退回到第 N 级就只从第 N 级续审，
  // 前 N-1 级沿用上一轮结果，不能一律写"从第 1 级重新开始"。
  parts.push(returnTarget.value > 0
    ? `退回到第 ${returnTarget.value} 级：修改后从第 ${returnTarget.value} 级继续审批，前 ${returnTarget.value - 1} 级沿用上一轮结果`
    : '退回到发起人：修改后重新提交，审批从第 1 级重新开始')
  return parts.join('。')
})

/** 选中原单或带 renew 进入时，把原单结束时间预填到开始时间（续假必须衔接）。 */
function prefillRenewStart(endTime) {
  if (!endTime || form.startTime) return
  form.startTime = String(endTime).replace(' ', 'T').slice(0, 19)
}

watch(() => form.parentId, (id) => {
  if (!id || isResubmit.value) return
  const parent = renewable.value.find((r) => r.id === Number(id))
  if (parent) prefillRenewStart(parent.endTime)
})

function slotText(row) { return formatLeaveRange(row) }

/** 表单是否被改动：用于路由离开前提醒，避免理由与附件被静默丢弃。 */
const dirty = ref(false)
watch(form, () => { dirty.value = true }, { deep: true })

onMounted(async () => {
  // 先拉实时资料覆盖登录快照；失败不阻塞表单填写，保留快照兜底。
  try {
    const p = (await getProfile()).data || {}
    profile.value = p
    store.setProfile(p)
  } catch (e) {
    // 资料接口不可用时沿用本地快照
  }
  const res = await listTypes()
  types.value = res.data || []
  const mineRes = await myRequests()
  mine.value = mineRes.data?.items || []
  if (renewId) {
    // 从“我的请假”点续假进来：自动勾选续假并关联原单
    isRenew.value = true
    form.parentId = renewId
    try {
      const parent = (await requestDetail(renewId)).data
      form.leaveTypeId = parent.leaveTypeId
      prefillRenewStart(parent.endTime)
    } catch (e) {
      ElMessage.warning('原请假单信息读取失败，请手动选择')
    }
  }
  if (resubmitId) {
    // 用当前版本内容回填，学生在此基础上修改
    const detail = (await requestDetail(resubmitId)).data
    form.leaveTypeId = detail.leaveTypeId
    form.startTime = detail.startTime || ''
    form.endTime = detail.endTime || ''
    form.offCampus = detail.offCampus || 'NO'
    form.destination = detail.destination || ''
    form.reason = detail.reason || ''
    returnTarget.value = Number(detail.returnTargetLevel) || 0
    // 退回意见在审批步骤里：取最近一条 RETURN 的 comment
    try {
      const steps = (await requestSteps(resubmitId)).data || []
      const lastReturn = [...steps].reverse().find((s) => s.action === 'RETURN')
      if (lastReturn?.comment) returnComment.value = lastReturn.comment
    } catch (e) {
      // 步骤读取失败不影响填写，提示语仍会说明将从第 1 级重审
    }
  }
  dirty.value = false
})

onBeforeRouteLeave(async () => {
  if (!dirty.value) return true
  try {
    await ElMessageBox.confirm('有未提交的请假内容，确定离开本页吗？', '离开确认', {
      type: 'warning',
      confirmButtonText: '离开',
      cancelButtonText: '继续填写'
    })
    return true
  } catch (e) {
    return false
  }
})

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  if (!form.startTime || !form.endTime) {
    ElMessage.warning('请选择请假起止时间')
    return
  }
  if (dayCount.value <= 0) {
    ElMessage.warning('结束时间必须晚于开始时间')
    return
  }
  const startTime = form.startTime
  const endTime = form.endTime
  if (form.offCampus === 'YES') {
    if (!form.destination.trim()) {
      ElMessage.warning('请填写外出地点')
      return
    }
  }
  if (form.reason.trim() === '') {
    ElMessage.warning('请填写请假理由')
    return
  }
  // 无论首次提交还是退回重提，病假缺诊断证明都在前端拦住，避免单据卡死在首级审批。
  if (needAttachment.value && !files.value.length) {
    ElMessage.warning('病假须上传诊断证明')
    return
  }
  if (!isResubmit.value && isRenew.value && !form.parentId) {
    ElMessage.warning('请选择要续期的原请假单')
    return
  }

  // 前置校验全部通过后，先进入复核弹窗，确认无误再真正提交。
  submitDraft.startTime = startTime
  submitDraft.endTime = endTime
  confirmVisible.value = true
}

async function doSubmit() {
  if (loading.value) return
  const { startTime, endTime } = submitDraft
  loading.value = true
  try {
    const payload = {
      leaveTypeId: form.leaveTypeId,
      startTime,
      endTime,
      periodSlot: null,
      offCampus: form.offCampus,
      destination: form.offCampus === 'YES' ? form.destination.trim() : null,
      reason: form.reason,
      parentId: !isResubmit.value && isRenew.value ? form.parentId : null
    }
    let requestId
    if (isResubmit.value) {
      await resubmitRequest(resubmitId, payload)
      requestId = resubmitId
    } else {
      const res = await submitRequest(payload)
      requestId = res.data
    }
    const failedFiles = []
    for (const item of files.value) {
      try {
        await uploadAttachment(requestId, item.raw)
      } catch (e) {
        failedFiles.push(item.name)
      }
    }
    if (failedFiles.length) {
      ElMessage.warning(`申请已提交，但附件上传失败：${failedFiles.join('、')}；可在“我的请假”详情里重新上传`)
    } else {
      ElMessage.success(isResubmit.value ? '已重新提交' : '提交成功，等待审批')
    }
    dirty.value = false
    confirmVisible.value = false
    await router.push({ path: '/my', query: { id: requestId } })
  } catch {
    // 请求层已提示失败；保留表单与附件，允许重试。
  } finally {
    loading.value = false
  }
}

/** 取消：有站内历史就退回上一层，没有就回“我的请假”，不留下点了没反应的情况。 */
function cancel() {
  if (window.history.length > 1) router.back()
  else router.push('/my')
}
</script>

<style scoped>
.resubmit-tip { margin-bottom: 16px; border-radius: var(--radius); }

/* 单栏聚焦：表单宽度上限 860，右侧不再挂摘要栏 */
.sheet { max-width: 860px; display: flex; flex-direction: column; gap: 16px; }

:deep(.el-form-item) { margin-bottom: 20px; }
:deep(.el-form-item:last-child) { margin-bottom: 0; }
:deep(.el-form-item__label) { font-size: 13.5px; font-weight: 500; color: var(--ink-600); padding-bottom: 6px; }
:deep(.el-input__wrapper), :deep(.el-textarea__inner) { background: var(--surface); }
:deep(.el-textarea__inner) { padding: 10px 12px; line-height: 1.7; }

/* 假别选择 */
.type-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(124px, 1fr));
  gap: 10px;
  width: 100%;
}
.type-option {
  position: relative;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  background: var(--surface);
  font-family: inherit;
  cursor: pointer;
  text-align: left;
  transition: border-color var(--dur) var(--ease), background var(--dur) var(--ease), box-shadow var(--dur) var(--ease);
}
.type-option:hover { border-color: var(--brand-200); background: var(--bg-subtle); }
.type-option.active {
  border-color: var(--brand-500);
  background: var(--brand-50);
  box-shadow: 0 0 0 1px var(--brand-500) inset;
}
.type-icon {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  background: var(--bg-subtle);
  color: var(--ink-500);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  flex: none;
  transition: background var(--dur) var(--ease), color var(--dur) var(--ease);
}
.type-option.active .type-icon { background: var(--brand-600); color: #fff; }
.type-name { font-size: 13px; font-weight: 600; color: var(--ink-800); }
.type-option.active .type-name { color: var(--brand-700); }
.type-req {
  position: absolute;
  top: 6px;
  right: 6px;
  font-size: 11.5px;
  color: var(--warning);
  background: var(--warning-soft);
  border-radius: 999px;
  padding: 0 6px;
}
.type-check { position: absolute; right: 7px; bottom: 6px; color: var(--brand-600); font-size: 12px; }

/* 起止时间：三列网格保证左右输入框等宽、标签基线对齐 */
.time-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 20px minmax(0, 1fr);
  align-items: end;
  gap: 10px;
}
/*
 * 两个时间项必须用同一套外边距：align-items 对齐的是「外边距盒」，
 * 通用规则里的 :last-child{margin-bottom:0} 只会命中「结束时间」，
 * 导致两项错位 20px。这里显式统一为 0，间距交给下面的 .meta-row 承担。
 */
:deep(.el-form-item.time-cell) { margin-bottom: 0; min-width: 0; }
.time-cell :deep(.el-date-editor) { width: 100%; }
.time-arrow {
  padding-bottom: 13px;
  color: var(--ink-300);
  font-size: 14px;
  text-align: center;
  line-height: 1;
}

.meta-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin: 12px 0 16px; }
.days-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--brand-700);
  background: var(--brand-50);
  border-radius: 999px;
  padding: 3px 10px;
  cursor: help;
}
.field-tip-inline { font-size: 13px; color: var(--ink-400); }
.field-tip {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 100%;
  margin-top: 8px;
  font-size: 13px;
  color: var(--ink-500);
  line-height: 1.6;
}
.field-tip .el-icon { color: var(--warning); }

/* 审批链：一行 chips，替代原来的卡片式预览 */
.chain {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  margin-bottom: 16px;
}
.chain-label { font-size: 13.5px; font-weight: 600; color: var(--ink-600); }
.chain-step {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--ink-700);
  background: var(--surface);
  border: 1px solid var(--line-light);
  border-radius: 999px;
  padding: 2px 10px 2px 4px;
}
.chain-idx {
  width: 17px;
  height: 17px;
  border-radius: 50%;
  background: var(--brand-50);
  color: var(--brand-600);
  font-size: 11px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.chain-note { font-size: 12.5px; color: var(--violet); }
.chain-empty { font-size: 13px; color: var(--ink-400); }

.renew-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.renew-select { width: 320px; max-width: 100%; }

/* 底部提交区：sticky 但不悬浮遮挡内容 */
.sheet-foot {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 12px 16px;
  background: rgba(255, 255, 255, .92);
  backdrop-filter: blur(8px);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  box-shadow: 0 -2px 12px rgba(26, 34, 48, .05);
}
.foot-meta { display: flex; align-items: center; gap: 6px; font-size: 12.5px; color: var(--ink-600); }
.progress-text b { color: var(--ink-900); font-weight: 650; }
.foot-dot { color: var(--ink-300); }
.foot-actions { display: flex; gap: 8px; }

/* 上传 */
.uploader { width: 100%; }
.uploader :deep(.el-upload) { width: 100%; }
.uploader :deep(.el-upload-dragger) { padding: 20px 16px; }
.upload-inner { display: flex; flex-direction: column; align-items: center; }
.upload-icon { font-size: 26px; color: var(--brand-500); margin-bottom: 6px; }
.upload-text { font-size: 13px; color: var(--ink-600); }
.upload-text em { font-style: normal; color: var(--brand-600); font-weight: 600; }
.upload-hint { font-size: 12.5px; color: var(--ink-400); margin-top: 3px; }

/* 确认弹窗 */
.confirm-alert { margin-bottom: 14px; border-radius: 8px; }
.confirm-grid { gap: 14px 20px; }
.reason-text { white-space: pre-wrap; line-height: 1.65; }
.muted { color: var(--ink-500); font-weight: 400; }

@media (max-width: 640px) {
  .time-row { grid-template-columns: minmax(0, 1fr); gap: 0; }
  .time-arrow { display: none; }
  .type-grid { grid-template-columns: 1fr 1fr; }
  .foot-actions { width: 100%; }
  .foot-actions .el-button { flex: 1; }
}
</style>
