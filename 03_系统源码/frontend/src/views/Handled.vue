<template>
  <el-card>
    <div class="bar">
      <div class="filters">
        <el-select v-model="typeFilter" placeholder="全部假别" clearable style="width: 160px">
          <el-option v-for="t in typeOptions" :key="t" :label="t" :value="t" />
        </el-select>
        <el-select v-model="classFilter" placeholder="全部班级" clearable style="width: 170px">
          <el-option v-for="c in classOptions" :key="c" :label="c" :value="c" />
        </el-select>
        <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                        range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"
                        style="width: 240px" />
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>
    <el-table :data="filteredItems" stripe v-loading="loading" size="small">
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
import { computed, onMounted, reactive, ref } from 'vue'
import { handledRequests } from '../api/leave'
import { fmtTime } from '../utils/format'
import { requestStatusLabel as statusLabel, requestStatusType as statusType } from '../utils/leaveStatus'

const loading = ref(false)
const error = ref(false)
const data = reactive({ items: [], page: 1, pageSize: 15, total: 0 })
const typeFilter = ref('')
const classFilter = ref('')
const dateRange = ref([])

const typeOptions = computed(() => [...new Set(data.items.map((r) => r.typeName).filter(Boolean))])
const classOptions = computed(() => [...new Set(data.items.map((r) => r.className).filter(Boolean))])

/** 纯前端本地筛选：假别、班级、处理日期范围。 */
const filteredItems = computed(() => data.items.filter((r) => {
  if (typeFilter.value && r.typeName !== typeFilter.value) return false
  if (classFilter.value && r.className !== classFilter.value) return false
  if (dateRange.value?.length === 2) {
    const day = (r.actedAt || '').slice(0, 10)
    if (day < dateRange.value[0] || day > dateRange.value[1]) return false
  }
  return true
}))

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
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.filters { display: flex; gap: 8px; flex-wrap: wrap; }
.pager { margin-top: 16px; justify-content: flex-end; }
.no { color: #6b7789; margin-left: 6px; font-size: 12px; }
</style>
