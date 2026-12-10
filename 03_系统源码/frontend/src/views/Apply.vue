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
      <el-descriptions-item label="学院">{{ user?.collegeName || '—' }}</el-descriptions-item>
      <el-descriptions-item label="年级班级" :span="3">
        {{ [user?.grade, user?.className].filter(Boolean).join(' · ') || '—' }}
      </el-descriptions-item>
    </el-descriptions>

    <el-form :model="form" label-width="110px" style="max-width: 640px; margin-top: 20px">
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
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          value-format="YYYY-MM-DDTHH:mm:ss"
          format="YYYY-MM-DD HH:mm"
          :default-time="defaultTime"
          style="width:100%"
        />
        <div class="tip">
          共 {{ dayCount }} 天（含首尾自然日）
          <span class="quick">
            <el-button link type="primary" @click="fillQuick(1)">今天</el-button>
            <el-button link type="primary" @click="fillQuick(2)">明天</el-button>
            <el-button link type="primary" @click="fillQuick(5)">本周（5 天）</el-button>
          </span>
        </div>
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
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listTypes, myRequests, submitRequest, resubmitRequest, requestDetail, uploadAttachment } from '../api/leave'
import { useUserStore } from '../store/user'
import { fmtTime } from '../utils/format'

const router = useRouter()
const route = useRoute()
/** 带 resubmit=<申请ID> 进入时，页面处于“退回后修改重提”模式。 */
const resubmitId = route.query.resubmit ? Number(route.query.resubmit) : null
const isResubmit = computed(() => !!resubmitId)
/** 带 renew=<申请ID> 进入时，页面处于“发起续假”模式。 */
const renewId = route.query.renew ? Number(route.query.renew) : null
const store = useUserStore()
const user = computed(() => store.user)

const types = ref([])
const mine = ref([])
const isRenew = ref(false)
const loading = ref(false)
const form = reactive({
  leaveTypeId: null,
  timeRange: [],
  offCampus: 'NO',
  departureTime: '',
  plannedReturnTime: '',
  destination: '',
  reason: '',
  parentId: null
})
/** 待上传的证明材料（先提交申请拿到 ID，再逐个上传到该申请）。 */
const files = ref([])

/** 时间选择器的默认时刻：上午 08:20 到下午 18:10，和作息表对齐。 */
const defaultTime = [new Date(2000, 0, 1, 8, 20, 0), new Date(2000, 0, 1, 18, 10, 0)]

/** 天数按自然日含首尾计算，与后端 naturalDays 保持一致，用于即时提示。 */
const dayCount = computed(() => {
  const range = form.timeRange
  if (!range || range.length !== 2 || !range[0] || !range[1]) return 0
  const start = new Date(range[0].replace('T', ' '))
  const end = new Date(range[1].replace('T', ' '))
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return 0
  const days = Math.floor((new Date(end.getFullYear(), end.getMonth(), end.getDate())
    - new Date(start.getFullYear(), start.getMonth(), start.getDate())) / 86400000) + 1
  return days > 0 ? days : 0
})

/** 快捷填充：今天/明天/本周，起止时刻固定 08:20–18:10，避免手滑选错。 */
function fillQuick(days) {
  const p = (n) => String(n).padStart(2, '0')
  const fmt = (d) => `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
  const start = new Date()
  const end = new Date()
  end.setDate(start.getDate() + days - 1)
  form.timeRange = [`${fmt(start)}T08:20:00`, `${fmt(end)}T18:10:00`]
}

/** 病假需要附诊断证明（与学校请假单注 1 一致）。 */
const needAttachment = computed(() => {
  const t = types.value.find((x) => x.id === form.leaveTypeId)
  return !!t?.needAttachment
})

/** 只有本人已批准/休假中的单可以续假。 */
const renewable = computed(() => mine.value.filter((r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)))

function slotText(row) {
  return `${fmtTime(row.startTime)} ~ ${fmtTime(row.endTime)}`
}

onMounted(async () => {
  const res = await listTypes()
  types.value = res.data || []
  const mineRes = await myRequests()
  mine.value = mineRes.data || []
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
    form.timeRange = detail.startTime && detail.endTime ? [detail.startTime, detail.endTime] : []
    form.offCampus = detail.offCampus || 'NO'
    form.departureTime = detail.departureTime || ''
    form.plannedReturnTime = detail.plannedReturnTime || ''
    form.destination = detail.destination || ''
    form.reason = detail.reason || ''
  }
})

async function onSubmit() {
  if (!form.leaveTypeId) return ElMessage.warning('请选择请假类别')
  if (!form.timeRange || form.timeRange.length !== 2) return ElMessage.warning('请选择请假起止时间')
  const [startTime, endTime] = form.timeRange
  if (endTime < startTime) return ElMessage.warning('结束时间不能早于开始时间')
  if (!form.offCampus) return ElMessage.warning('请选择是否离校')
  if (form.offCampus === 'YES') {
    if (!form.departureTime || !form.plannedReturnTime) return ElMessage.warning('请填写离校时间和返校时间')
    if (form.plannedReturnTime < form.departureTime) return ElMessage.warning('返校时间不能早于离校时间')
    if (!form.destination.trim()) return ElMessage.warning('请填写外出地点')
  }
  if (form.reason.trim() === '') return ElMessage.warning('请填写请假理由')
  if (!isResubmit.value && needAttachment.value && !files.value.length) {
    return ElMessage.warning('病假须上传诊断证明')
  }
  if (!isResubmit.value && isRenew.value && !form.parentId) return ElMessage.warning('请选择要续期的原请假单')

  loading.value = true
  try {
    const payload = {
      leaveTypeId: form.leaveTypeId,
      startTime,
      endTime,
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
    router.push('/my')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.header-info { margin-bottom: 4px; }
.tip { font-size: 12px; color: #909399; line-height: 1.6; }
</style>
