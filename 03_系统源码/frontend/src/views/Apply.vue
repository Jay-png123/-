<template>
  <el-card>
    <el-alert
      v-if="isResubmit"
      type="warning"
      :closable="false"
      show-icon
      title="该申请被退回补充：修改后重新提交，审批将从第 1 级重新开始"
      style="margin-bottom:12px"
    />

    <el-descriptions :column="3" border class="header-info">
      <el-descriptions-item label="申请人">{{ user?.realName || '—' }}</el-descriptions-item>
      <el-descriptions-item label="学号">{{ user?.studentNo || '—' }}</el-descriptions-item>
      <el-descriptions-item label="学院">{{ user?.collegeName || '未分配学院' }}</el-descriptions-item>
      <el-descriptions-item label="年级班级" :span="3">
        {{ [user?.grade, user?.className].filter(Boolean).join(' · ') || '未分配班级' }}
      </el-descriptions-item>
    </el-descriptions>

    <div v-if="dayCount > 0" class="route-preview">
      <template v-if="preview.tiers.length">
        <span class="route-label">本次 {{ dayCountText }} → 审批层级：</span>
        <el-tag v-for="(t, i) in preview.tiers" :key="i" size="small" class="route-tag">
          {{ t.roleName || t.roleCode }}
        </el-tag>
        <span v-if="preview.referral" class="hint">；末级通过后转休学办理</span>
      </template>
      <span v-else class="hint">选定假别与时间后显示审批层级</span>
    </div>

    <el-form :model="form" :rules="rules" ref="formRef" label-width="110px" style="max-width: 640px; margin-top: 20px" @submit.prevent>
      <el-form-item label="请假类别">
        <el-radio-group v-model="form.leaveTypeId">
          <el-radio v-for="t in types" :key="t.id" :value="t.id">{{ t.name }}</el-radio>
        </el-radio-group>
        <div v-if="needAttachment" class="tip">病假需提供校医疗所认可的县（区）级以上医院诊断证明</div>
      </el-form-item>

      <el-form-item v-if="!isResubmit" label="是否续假">
        <el-switch v-model="isRenew" />
      </el-form-item>

      <el-form-item v-if="!isResubmit && isRenew" label="原请假单">
        <el-select v-model="form.parentId" placeholder="选择要续期的请假单" style="width:100%">
          <el-option
            v-for="r in renewable"
            :key="r.id"
            :label="`${r.requestNo}（${r.typeName} ${slotText(r)}）`"
            :value="r.id"
          />
        </el-select>
        <div v-if="isRenew && !renewable.length" class="tip">暂无可续期的已批准请假单</div>
      </el-form-item>

      <el-form-item label="请假时间">
        <el-date-picker
          v-model="form.timeRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          format="YYYY-MM-DD"
          :default-time="defaultTime"
          style="width:100%"
          @change="onRangeChange"
        />
        <el-radio-group v-model="form.periodSlot" class="slot-group" @change="onSlotChange">
          <el-radio value="">全天</el-radio>
          <el-radio value="MORNING">上午</el-radio>
          <el-radio value="AFTERNOON">下午</el-radio>
          <el-radio value="EVENING">晚上</el-radio>
        </el-radio-group>
        <div v-if="dayCount > 0" class="tip">{{ dayCountText }}</div>
      </el-form-item>

      <el-form-item label="是否离校">
        <el-radio-group v-model="form.offCampus">
          <el-radio value="NO">不离校</el-radio>
          <el-radio value="YES">离校</el-radio>
        </el-radio-group>
      </el-form-item>

      <template v-if="form.offCampus === 'YES'">
        <el-form-item label="离校时间">
          <el-date-picker
            v-model="form.departureTime"
            type="datetime"
            placeholder="选择离校时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width:100%"
          />
        </el-form-item>

        <el-form-item label="返校时间">
          <el-date-picker
            v-model="form.plannedReturnTime"
            type="datetime"
            placeholder="选择计划返校时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width:100%"
          />
        </el-form-item>

        <el-form-item label="外出地点">
          <el-input v-model="form.destination" maxlength="200" show-word-limit
                    placeholder="请填写外出地点/去向" />
        </el-form-item>
      </template>

      <el-form-item label="请假理由">
        <el-input v-model="form.reason" type="textarea" :rows="4" maxlength="500" show-word-limit
                  placeholder="请如实填写请假事由（虚构数据仅用于演示）" />
      </el-form-item>

      <el-form-item label="证明材料">
        <el-upload
          v-model:file-list="files"
          :auto-upload="false"
          :limit="5"
          accept=".pdf,.jpg,.jpeg,.png"
          multiple
          :on-change="onFileChange"
        >
          <el-button>选择文件</el-button>
          <template #tip>
            <div class="tip">支持 PDF / JPG / PNG，单个不超过 10MB，最多 5 个；病假须上传诊断证明</div>
          </template>
        </el-upload>
      </el-form-item>

      <el-form-item>
        <el-button type="primary" :loading="loading" @click="onSubmit">
          {{ isResubmit ? '重新提交' : '提交申请' }}
        </el-button>
        <el-button @click="router.back()">取消</el-button>
      </el-form-item>
    </el-form>
  </el-card>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listTypes, myRequests, submitRequest, resubmitRequest, requestDetail, uploadAttachment, routePreview } from '../api/leave'
import { getProfile } from '../api/profile'
import { useUserStore } from '../store/user'
import { fmtMinute } from '../utils/format'
import { PERIOD_SLOTS, ALL_DAY_TIME as ALL_DAY_TIME_SLOT } from '../utils/periodSlots'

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
  timeRange: [],
  periodSlot: '',
  offCampus: 'NO',
  departureTime: '',
  plannedReturnTime: '',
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
  timeRange: [{ required: true, message: '请选择请假起止时间', trigger: 'change' }],
  periodSlot: [{ required: false, trigger: 'change' }],
  offCampus: [{ required: true, message: '请选择是否离校', trigger: 'change' }],
  destination: [{ required: true, message: '请填写外出地点', trigger: 'blur' }],
  reason: [{ required: true, message: '请填写请假理由', trigger: 'blur' }]
}

/** 各时段对应的起止时刻与标签，统一引用公共时段模块。 */
const SLOT_TIME = Object.fromEntries(Object.entries(PERIOD_SLOTS).map(([k, v]) => [k, v.time]))
const SLOT_LABEL = Object.fromEntries(Object.entries(PERIOD_SLOTS).map(([k, v]) => [k, v.label]))
const ALL_DAY_TIME = [...ALL_DAY_TIME_SLOT]

/** 时间选择器的默认时刻：上午 08:20 到下午 18:10，和作息表对齐。 */
const defaultTime = [new Date(2000, 0, 1, 8, 20, 0), new Date(2000, 0, 1, 18, 10, 0)]

/** 是否为单日单时段（半天）。 */
const isHalfDay = computed(() => !!form.periodSlot)

/** 天数：半天按 0.5 天；全天按自然日含首尾计算，与后端 naturalDays 口径一致。 */
const dayCount = computed(() => {
  if (isHalfDay.value) return 0.5
  const range = form.timeRange
  if (!range || range.length !== 2 || !range[0] || !range[1]) return 0
  const start = new Date(`${range[0]}T00:00:00`)
  const end = new Date(`${range[1]}T00:00:00`)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 0
  const days = Math.floor((end.getTime() - start.getTime()) / 86400000) + 1
  return days > 0 ? days : 0
})

/** 时段提示文案：未选日期不显示天数；半天显示 0.5 天与时段名，全天显示自然日天数。 */
const dayCountText = computed(() => {
  if (!form.timeRange?.length || !form.timeRange[0]) return ''
  if (isHalfDay.value) return `0.5 天（${SLOT_LABEL[form.periodSlot]}）`
  return `共 ${dayCount.value} 天（含首尾自然日）`
})

/** 审批链预览：按假别与天数返回将经过的层级（只读，不写库）。 */
const preview = ref({ tiers: [], referral: false })
let previewSeq = 0
async function loadPreview() {
  if (!form.leaveTypeId || dayCount.value <= 0) {
    preview.value = { tiers: [], referral: false }
    return
  }
  const seq = ++previewSeq
  try {
    const res = await routePreview({ leaveTypeId: form.leaveTypeId, days: dayCount.value })
    if (seq !== previewSeq) return
    preview.value = res.data || { tiers: [], referral: false }
  } catch (e) {
    if (seq === previewSeq) preview.value = { tiers: [], referral: false }
  }
}
watch(() => [form.leaveTypeId, dayCount.value], loadPreview)

/** 单日单时段：选定上午/下午/晚上时，结束日期必须对齐开始日期。 */
function clampToSingleDay() {
  if (form.periodSlot && form.timeRange?.length === 2 && form.timeRange[0] !== form.timeRange[1]) {
    form.timeRange = [form.timeRange[0], form.timeRange[0]]
  }
}
function onRangeChange() { clampToSingleDay() }
async function onSlotChange() {
  // 跨日选择时段时不静默压缩日期范围，先询问用户是否确认改为单日。
  if (form.periodSlot && form.timeRange?.length === 2 && form.timeRange[0] !== form.timeRange[1]) {
    try {
      await ElMessageBox.confirm('上午/下午/晚上仅支持同一天，是否将结束日期改为与开始日期同一天？', '时段调整', {
        type: 'warning',
        confirmButtonText: '调整为单日',
        cancelButtonText: '取消'
      })
      clampToSingleDay()
    } catch (e) {
      // 用户取消：回退时段选择为全天
      form.periodSlot = ''
    }
    return
  }
  clampToSingleDay()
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

function slotText(row) {
  return `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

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
    } catch (e) {
      ElMessage.warning('原请假单信息读取失败，请手动选择')
    }
  }
  if (resubmitId) {
    // 用当前版本内容回填，学生在此基础上修改
    const detail = (await requestDetail(resubmitId)).data
    form.leaveTypeId = detail.leaveTypeId
    form.timeRange = detail.startTime && detail.endTime ? [detail.startTime.slice(0, 10), detail.endTime.slice(0, 10)] : []
    form.periodSlot = detail.periodSlot || ''
    form.offCampus = detail.offCampus || 'NO'
    form.departureTime = detail.departureTime || ''
    form.plannedReturnTime = detail.plannedReturnTime || ''
    form.destination = detail.destination || ''
    form.reason = detail.reason || ''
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

  const [startDate, endDate] = form.timeRange
  if (endDate < startDate) {
    ElMessage.warning('结束时间不能早于开始时间')
    return
  }
  const slot = form.periodSlot || null
  if (slot && startDate !== endDate) {
    ElMessage.warning('上午/下午/晚上只能选择同一天')
    return
  }
  const [sT, eT] = slot ? SLOT_TIME[slot] : ALL_DAY_TIME
  const startTime = `${startDate}T${sT}`
  const endTime = `${endDate}T${eT}`
  if (form.offCampus === 'YES') {
    if (!form.departureTime || !form.plannedReturnTime) {
      ElMessage.warning('请填写离校时间和返校时间')
      return
    }
    if (form.plannedReturnTime < form.departureTime) {
      ElMessage.warning('返校时间不能早于离校时间')
      return
    }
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

  loading.value = true
  try {
    const payload = {
      leaveTypeId: form.leaveTypeId,
      startTime,
      endTime,
      periodSlot: slot,
      offCampus: form.offCampus,
      departureTime: form.offCampus === 'YES' ? form.departureTime : null,
      plannedReturnTime: form.offCampus === 'YES' ? form.plannedReturnTime : null,
      destination: form.offCampus === 'YES' ? form.destination.trim() : null,
      reason: form.reason,
      parentId: !isResubmit.value && isRenew.value ? form.parentId : null
    }
    let requestId
    if (isResubmit.value) {
      await resubmitRequest(resubmitId, payload)
      requestId = resubmitId
      ElMessage.success('已重新提交，审批将从第 1 级重新开始')
    } else {
      const res = await submitRequest(payload)
      requestId = res.data
    }
    const failed = []
    for (const item of files.value) {
      try {
        await uploadAttachment(requestId, item.raw)
      } catch (e) {
        failed.push(item.name)
      }
    }
    if (failed.length) {
      ElMessage.warning(`申请已提交，但附件上传失败：${failed.join('、')}；可在“我的请假”详情里重新上传`)
    } else if (!isResubmit.value) {
      ElMessage.success('提交成功，等待审批')
    }
    dirty.value = false
    router.push('/my')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.header-info { margin-bottom: 4px; }
.route-preview { margin: 12px 0 4px; display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.route-label { font-size: var(--app-fs-sm); color: var(--app-text-2); }
.route-tag { margin-right: 4px; }
.slot-group { margin: 8px 0 0; }
.tip { font-size: 12px; color: #6b7789; line-height: 1.6; }
</style>
