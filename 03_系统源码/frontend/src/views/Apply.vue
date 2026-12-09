<template>
  <el-card>
    <h3>新建请假申请</h3>
    <el-form :model="form" label-width="100px" style="max-width: 520px">
      <el-form-item label="请假类型">
        <el-select v-model="form.leaveTypeId" placeholder="请选择">
          <el-option v-for="t in types" :key="t.id" :label="t.name" :value="t.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="起止时间">
        <el-date-picker v-model="range" type="datetimerange" range-separator="至" start-placeholder="开始" end-placeholder="结束" />
      </el-form-item>
      <el-form-item label="节数">
        <el-input-number v-model="form.periodCount" :min="0" :step="1" :precision="0" placeholder="无排课填 0" />
        <span style="margin-left: 12px; color: #909399; font-size: 12px;">按课表节次单独填报，不由天数推算</span>
      </el-form-item>
      <el-form-item label="请假原因">
        <el-input v-model="form.reason" type="textarea" :rows="4" maxlength="500" show-word-limit />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="loading" @click="onSubmit">提交申请</el-button>
        <el-button @click="router.back()">取消</el-button>
      </el-form-item>
    </el-form>
  </el-card>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listTypes, submitRequest } from '../api/leave'

const router = useRouter()
const types = ref([])
const range = ref([])
const loading = ref(false)
const form = reactive({ leaveTypeId: null, reason: '', periodCount: null })

onMounted(async () => {
  const res = await listTypes()
  types.value = res.data || []
})

async function onSubmit() {
  if (!form.leaveTypeId || !range.value?.length || !form.reason || form.periodCount === null) {
    ElMessage.warning('请完整填写类型、时间、节数和原因')
    return
  }
  loading.value = true
  try {
    await submitRequest({
      leaveTypeId: form.leaveTypeId,
      startTime: range.value[0],
      endTime: range.value[1],
      reason: form.reason,
      periodCount: form.periodCount
    })
    ElMessage.success('提交成功')
    router.push('/my')
  } finally {
    loading.value = false
  }
}
</script>
