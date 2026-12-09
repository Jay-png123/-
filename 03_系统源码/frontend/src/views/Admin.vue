<template>
  <el-card>
    <el-tabs v-model="tab" @tab-change="onTabChange">
      <!-- 待归档 -->
      <el-tab-pane label="待归档申请" name="archivable">
        <div class="bar">
          <span class="hint">已销假、尚未归档的申请；归档后状态变为「已归档」，只读留档。</span>
          <el-button :loading="loadingA" @click="loadArchivable">刷新</el-button>
        </div>
        <el-table :data="archivable.items" stripe v-loading="loadingA">
          <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
          <el-table-column prop="studentName" label="学生" width="100" />
          <el-table-column prop="className" label="班级" width="150" />
          <el-table-column prop="typeName" label="假别" width="90" />
          <el-table-column label="开始" width="150">
            <template #default="{ row }">{{ fmtTime(row.startTime) }}</template>
          </el-table-column>
          <el-table-column label="结束" width="150">
            <template #default="{ row }">{{ fmtTime(row.endTime) }}</template>
          </el-table-column>
          <el-table-column prop="days" label="天数" width="70" />
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click="onArchive(row)">归档</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!loadingA && !archivable.items.length" description="暂无待归档申请" />
        <el-pagination
          class="pager"
          layout="total, prev, pager, next"
          :total="archivable.total"
          :page-size="archivable.pageSize"
          :current-page="archivable.page"
          @current-change="onArchivablePage"
        />
      </el-tab-pane>

      <!-- 审计日志 -->
      <el-tab-pane label="审计日志" name="audit">
        <div class="bar">
          <el-select v-model="action" placeholder="全部动作" clearable style="width:220px" @change="onActionChange">
            <el-option v-for="a in actions" :key="a" :label="a" :value="a" />
          </el-select>
          <el-button :loading="loadingL" @click="loadLogs">刷新</el-button>
        </div>
        <el-table :data="logs.items" stripe v-loading="loadingL" size="small">
          <el-table-column label="时间" width="160">
            <template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template>
          </el-table-column>
          <el-table-column prop="operatorRoleCode" label="操作人角色" width="130">
            <template #default="{ row }">{{ roleLabel(row.operatorRoleCode) }}</template>
          </el-table-column>
          <el-table-column prop="actionCode" label="动作" width="200" show-overflow-tooltip />
          <el-table-column prop="targetType" label="对象" width="130" />
          <el-table-column prop="targetId" label="对象ID" width="90" />
          <el-table-column prop="result" label="结果" width="100">
            <template #default="{ row }">
              <el-tag :type="row.result === 'SUCCESS' ? 'success' : (row.result === 'DENIED' ? 'danger' : 'info')" size="small">
                {{ row.result }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="说明" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ noteOf(row.detailJson) }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!loadingL && !logs.items.length" description="暂无审计记录" />
        <el-pagination
          class="pager"
          layout="total, prev, pager, next"
          :total="logs.total"
          :page-size="logs.pageSize"
          :current-page="logs.page"
          @current-change="onLogsPage"
        />
      </el-tab-pane>
    </el-tabs>
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listArchivable, listAuditLogs, listAuditActions } from '../api/admin'
import { archiveRequest } from '../api/leave'
import { fmtTime, roleLabel } from '../utils/format'

const tab = ref('archivable')
const action = ref('')
const actions = ref([])
const loadingA = ref(false)
const loadingL = ref(false)

const archivable = reactive({ items: [], page: 1, pageSize: 10, total: 0 })
const logs = reactive({ items: [], page: 1, pageSize: 15, total: 0 })

/** 审计日志的说明字段存的是 JSON，这里取出 note 便于阅读。 */
function noteOf(json) {
  if (!json) return '—'
  try {
    const obj = JSON.parse(json)
    return obj.note || json
  } catch (e) {
    return json
  }
}

async function loadArchivable() {
  loadingA.value = true
  try {
    const res = await listArchivable({ page: archivable.page, pageSize: archivable.pageSize })
    Object.assign(archivable, res.data)
  } finally {
    loadingA.value = false
  }
}

async function loadLogs() {
  loadingL.value = true
  try {
    const res = await listAuditLogs({ page: logs.page, pageSize: logs.pageSize, action: action.value || undefined })
    Object.assign(logs, res.data)
  } finally {
    loadingL.value = false
  }
}

function onArchivablePage(p) {
  archivable.page = p
  loadArchivable()
}

function onLogsPage(p) {
  logs.page = p
  loadLogs()
}

function onActionChange() {
  logs.page = 1
  loadLogs()
}

function onTabChange(name) {
  if (name === 'audit' && !logs.items.length) loadLogs()
}

async function onArchive(row) {
  await ElMessageBox.confirm(
    `确认归档申请 ${row.requestNo}？归档后该申请只读保留。`, '归档确认', { type: 'warning' })
  await archiveRequest(row.id)
  ElMessage.success('已归档')
  loadArchivable()
}

onMounted(async () => {
  const res = await listAuditActions()
  actions.value = res.data || []
  loadArchivable()
})
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; gap: 12px; }
.hint { color: #909399; font-size: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
