<template>
  <el-card>
    <div class="bar">
      
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-table :data="data.items" stripe v-loading="loading" size="small">
      <el-table-column label="类型" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.kind === 'CHECKIN' ? 'success' : 'primary'">
            {{ row.kind === 'CHECKIN' ? '销假核验' : '审批' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="requestNo" label="单号" width="190" show-overflow-tooltip />
      <el-table-column label="学生" width="140">
        <template #default="{ row }">{{ row.studentName }}<span class="no">{{ row.studentNo }}</span></template>
      </el-table-column>
      <el-table-column prop="className" label="班级" width="140" />
      <el-table-column prop="typeName" label="假别" width="80" />
      <el-table-column prop="days" label="天数" width="70" />
      <el-table-column label="结果" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="resultType(row)">{{ resultLabel(row) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="comment" label="意见" min-width="160" show-overflow-tooltip />
      <el-table-column label="处理时间" width="150">
        <template #default="{ row }">{{ fmtTime(row.actedAt) }}</template>
      </el-table-column>
      <el-table-column label="申请状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </el-empty>
    <el-pagination class="pager" layout="total, prev, pager, next" :total="data.total"
                   :page-size="data.pageSize" :current-page="data.page"
                   @current-change="onPage" />
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { handledRequests } from '../api/leave'
import { fmtTime } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'

const loading = ref(false)
const error = ref(false)
const data = reactive({ items: [], page: 1, pageSize: 15, total: 0 })

const labels = {
  APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充',
  RETURNED: '已返校', NOT_RETURNED: '未返校',
  UNABLE_TO_VERIFY: '无法核实', DATE_DISCREPANCY: '日期不符'
}
const resultLabel = (row) => labels[row.action] || row.action || '—'
const resultType = (row) => {
  if (row.kind === 'CHECKIN') return row.action === 'RETURNED' ? 'success' : 'warning'
  return row.action === 'APPROVE' ? 'success' : (row.action === 'REJECT' ? 'danger' : 'warning')
}

async function load() {
  loading.value = true
  error.value = false
  try {
    const res = await handledRequests({ page: data.page, pageSize: data.pageSize })
    Object.assign(data, res.data)
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
  }
}

function onPage(p) {
  data.page = p
  load()
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: flex-end; align-items: center; margin-bottom: 16px; }
.pager { margin-top: 16px; justify-content: flex-end; }
.no { color: #6b7789; margin-left: 6px; font-size: 12px; }
</style>
