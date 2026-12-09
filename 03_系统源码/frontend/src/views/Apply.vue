<template>
  <el-card>
    <h3 style="margin-top:0">{{ isResubmit ? '修改并重新提交申请' : '学生请（续）假申请' }}</h3>
    <el-alert
      v-if="isResubmit"
      type="warning"
      :closable="false"
      show-icon
      title="该申请被退回补充：修改后重新提交，审批将从第 1 级重新开始"
      style="margin-bottom:12px"
    />

    <el-descriptions :column="2" border class="header-info">
      <el-descriptions-item label="学号">{{ user?.studentNo || '—' }}</el-descriptions-item>
      <el-descriptions-item label="姓名">{{ user?.realName || '—' }}</el-descriptions-item>
      <el-descriptions-item label="学院">{{ user?.collegeName || '—' }}</el-descriptions-item>
      <el-descriptions-item label="年级班级">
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
        <span class="tip" style="margin-left:12px">续假需关联本人已批准的请假单</span>
      </el-form-item>

      <el-form-item v-if="!isResubmit && isRenew" label="原请假单">
        <el-select v-model="form.parentId" placeholder="选择要续期的请假单" style="width:100%">
          <el-option
            v-for="r in renewable"
            :key="r.id"
            :label="`${r.requestNo}（${r.typeName} ${fmtTime(r.startTime)} ~ ${fmtTime(r.endTime)}）`"
            :value="r.id"
          />
        </el-select>
        <div v-if="isRenew && !renewable.length" class="tip">暂无可续期的已批准请假单</div>
      </el-form-item>

      <el-form-item label="请假时间">
        <el-date-picker
          v-model="range"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          value-format="YYYY-MM-DDTHH:mm:ss"
          style="width:100%"
        />
        <div class="tip">
          共计 <b>{{ days ?? '—' }}</b> 天（自然日含首尾，周末与法定节假日照计）
        </div>
      </el-form-item>

      <el-form-item label="节数">
        <el-input-number v-model="form.periodCount" :min="0" :step="1" :precision="0" />
        <span class="tip" style="margin-left:12px">请假时段涉及的课表节次，无排课填 0</span>
      </el-form-item>

      <el-form-item label="请假课程">
        <el-input v-model="form.leaveCourses" maxlength="500" show-word-limit placeholder="如：数据结构、计算机网络（可留空）" />
      </el-form-item>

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

    <el-alert type="info" :closable="false" title="审批规则（学校请假及考勤管理规定）" class="rule-tip">
      <div>3 天以内（含 3 天）：辅导员</div>
      <div>3 天以上 1 周以内：辅导员 → 学院分管领导</div>
      <div>1 周以上 2 周以内：辅导员 → 学院分管领导 → 院长</div>
      <div>2 周以上 6 周以内（含 6 周）：辅导员 → 学院分管领导 → 院长 → 党政联席会</div>
      <div>超过 6 周：走完上述四级后转休学办理；请假期满后须在 3 日内销假</div>
    </el-alert>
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
const range = ref([])
const isRenew = ref(false)
const loading = ref(false)
const form = reactive({
  leaveTypeId: null,
  periodCount: null,
  leaveCourses: '',
  reason: '',
  parentId: null
})
/** 待上传的证明材料（先提交申请拿到 ID，再逐个上传到该申请）。 */
const files = ref([])

/** 病假需要附诊断证明（与学校请假单注 1 一致）。 */
const needAttachment = computed(() => {
  const t = types.value.find((x) => x.id === form.leaveTypeId)
  return !!t?.needAttachment
})

/** 只有本人已批准/休假中的单可以续假。 */
const renewable = computed(() => mine.value.filter((r) => ['APPROVED', 'ON_LEAVE'].includes(r.status)))

/** 自然日含首尾：与后端计算口径一致，仅用于即时预览。 */
const days = computed(() => {
  if (!range.value?.length) return null
  const [s, e] = range.value
  if (!s || !e || e < s) return null
  const d0 = new Date(s.slice(0, 10))
  const d1 = new Date(e.slice(0, 10))
  if (Number.isNaN(d0.getTime()) || Number.isNaN(d1.getTime())) return null
  return Math.round((d1 - d0) / 86400000) + 1
})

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
    form.periodCount = detail.periodCount ?? 0
    form.leaveCourses = detail.leaveCourses || ''
    form.reason = detail.reason || ''
    if (detail.startTime && detail.endTime) range.value = [detail.startTime, detail.endTime]
  }
})

async function onSubmit() {
  if (!form.leaveTypeId) return ElMessage.warning('请选择请假类别')
  if (!range.value?.length) return ElMessage.warning('请选择请假时间')
  if (range.value[1] < range.value[0]) return ElMessage.warning('结束时间不能早于开始时间')
  if (form.periodCount === null || form.periodCount === undefined) return ElMessage.warning('请填写节数（无排课填 0）')
  if (form.reason.trim() === '') return ElMessage.warning('请填写请假理由')
  if (!isResubmit.value && isRenew.value && !form.parentId) return ElMessage.warning('请选择要续期的原请假单')

  loading.value = true
  try {
    const payload = {
      leaveTypeId: form.leaveTypeId,
      startTime: range.value[0],
      endTime: range.value[1],
      reason: form.reason,
      periodCount: form.periodCount,
      leaveCourses: form.leaveCourses || null,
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
.rule-tip { margin-top: 8px; max-width: 720px; }
.rule-tip div { font-size: 12px; line-height: 1.8; }
</style>
