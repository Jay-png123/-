<template>
  <el-card>
    <div class="bar">
      <h3>我处理过的事项</h3>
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
    <el-empty v-if="!loading && !data.items.length" description="你还没有处理过事项" :image-size="70" />
    <el-pagination class="pager" layout="total, prev, pager, next" :total="data.total"
                   :page-size="data.pageSize" :current-page="data.page"
                   @current-change="onPage" />
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { handledRequests } from '../api/leave'
import { fmtTime } from '../utils/format'

const loading = ref(false)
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

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], REFERRED: ['转休学', 'warning'],
  COMPLETED: ['已销假', 'success'], ARCHIVED: ['已归档', 'info']
}
const statusLabel = (s) => statusMap[s]?.[0] || s
const statusType = (s) => statusMap[s]?.[1] || 'info'

async function load() {
  loading.value = true
  try {
    const res = await handledRequests({ page: data.page, pageSize: data.pageSize })
    Object.assign(data, res.data)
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
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
.no { color: #909399; margin-left: 6px; font-size: 12px; }
</style>
