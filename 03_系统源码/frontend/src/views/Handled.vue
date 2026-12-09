<template>
  <el-card>
    <div class="bar">
      <h3>我处理过的申请</h3>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-table :data="data.items" stripe v-loading="loading" size="small">
      <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
      <el-table-column prop="studentName" label="学生" width="100" />
      <el-table-column prop="className" label="班级" width="150" />
      <el-table-column prop="typeName" label="假别" width="80" />
      <el-table-column prop="days" label="天数" width="70" />
      <el-table-column label="我的处理" width="110">
        <template #default="{ row }">
          <el-tag :type="row.action === 'APPROVE' ? 'success' : (row.action === 'REJECT' ? 'danger' : 'warning')" size="small">
            {{ actionLabel(row.action) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="comment" label="意见" min-width="180" show-overflow-tooltip />
      <el-table-column label="处理时间" width="160">
        <template #default="{ row }">{{ fmtTime(row.actedAt) }}</template>
      </el-table-column>
      <el-table-column label="申请状态" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loading && !data.items.length" description="你还没有处理过申请" />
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

const actionLabels = { APPROVE: '通过', REJECT: '驳回', RETURN: '退回补充' }
const actionLabel = (a) => actionLabels[a] || a || '—'

const statusMap = {
  PENDING: ['审批中', 'warning'], APPROVED: ['已批准', 'success'], REJECTED: ['已驳回', 'danger'],
  RETURNED: ['退回补充', 'info'], REVOKED: ['已撤销', 'info'], REFERRED: ['转休学办理', 'warning'],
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
</style>
