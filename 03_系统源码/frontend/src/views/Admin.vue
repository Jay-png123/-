<template>
  <el-card>
    <el-tabs v-model="tab" @tab-change="onTabChange">
      <!-- 待归档 -->
      <el-tab-pane label="待归档" name="archivable">
        <div class="bar">
          <el-button :loading="loading" @click="loadArchivable">刷新</el-button>
        </div>
        <el-table :data="archivable.items" stripe v-loading="loading">
          <el-table-column prop="requestNo" label="单号" width="200" show-overflow-tooltip />
          <el-table-column prop="studentName" label="学生" width="100" />
          <el-table-column prop="className" label="班级" width="150" />
          <el-table-column prop="typeName" label="假别" width="90" />
          <el-table-column label="请假时段" min-width="170">
            <template #default="{ row }">{{ slotText(row) }}</template>
          </el-table-column>
          <el-table-column label="时长" width="80">
            <template #default="{ row }">{{ formatDays(row) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button link type="primary" @click="onArchive(row)">归档</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!loading && archivableError" description="加载失败，请点击重试" :image-size="70">
          <el-button type="primary" plain @click="loadArchivable">重新加载</el-button>
        </el-empty>
        <el-empty v-else-if="!loading && !archivable.items.length" description="暂无待归档申请" />
        <el-pagination class="pager" layout="total, prev, pager, next" :total="archivable.total"
                       :page-size="archivable.pageSize" :current-page="archivable.page"
                       @current-change="(p) => { archivable.page = p; loadArchivable() }" />
      </el-tab-pane>

      <!-- 账号 -->
      <el-tab-pane label="账号与授权" name="users">
        <div class="bar">
          <el-input v-model="userKeyword" placeholder="按账号或姓名搜索" clearable style="width:240px"
                    @keyup.enter="loadUsers" @clear="loadUsers" />
          <el-button :loading="loading" @click="loadUsers">查询</el-button>
        </div>
        <el-table :data="users.items" stripe v-loading="loading" size="small">
          <el-table-column prop="username" label="账号" width="120" />
          <el-table-column prop="realName" label="姓名" width="110" />
          <el-table-column label="学号/工号" width="130">
            <template #default="{ row }">{{ row.studentNo || row.username }}</template>
          </el-table-column>
          <el-table-column label="角色" width="170">
            <template #default="{ row }">
              <el-select :model-value="row.roles[0]" size="small" @change="(v) => onRoleChange(row, v)">
                <el-option v-for="r in roleOptions" :key="r.code" :label="r.label" :value="r.code" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="数据范围" width="220">
            <template #default="{ row }">
              <el-tag v-for="(s, i) in row.scopes" :key="i" size="small" class="scope-tag">
                {{ s.name }}
              </el-tag>
              <span v-if="!row.scopes.length" class="hint">未设置</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-switch :model-value="row.enabled === 1" @change="(v) => onEnabledChange(row, v)" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button link type="primary" @click="openScope(row)">设置范围</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination class="pager" layout="total, prev, pager, next" :total="users.total"
                       :page-size="users.pageSize" :current-page="users.page"
                       @current-change="(p) => { users.page = p; loadUsers() }" />
      </el-tab-pane>

      <!-- 假别 -->
      <el-tab-pane label="假别" name="types">
        <el-table :data="types" stripe size="small" v-loading="loading">
          <el-table-column prop="code" label="编码" width="140" />
          <el-table-column prop="name" label="名称" width="120" />
          <el-table-column label="是否需附件" width="120">
            <template #default="{ row }">{{ row.needAttachment === 1 ? '需要' : '不需要' }}</template>
          </el-table-column>
          <el-table-column label="启用" width="100">
            <template #default="{ row }">
              <el-switch :model-value="row.enabled === 1" @change="(v) => onTypeEnabled(row, v)" />
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 审批规则 -->
      <el-tab-pane label="审批规则" name="rules">
        <div class="bar">
          <el-button :loading="loading" @click="loadRules">刷新</el-button>
        </div>
        <el-table :data="rules" stripe size="small" v-loading="loading">
          <el-table-column prop="ruleSetVersion" label="版本" width="70" />
          <el-table-column label="天数区间" width="180">
            <template #default="{ row }">
              {{ row.minInclusive === 1 ? '≥' : '>' }} {{ row.minDays }}
              <span v-if="row.maxDays != null"> ~ {{ row.maxInclusive === 1 ? '≤' : '<' }} {{ row.maxDays }}</span>
              <span v-else> 以上</span>
            </template>
          </el-table-column>
          <el-table-column prop="routeKind" label="路由类型" width="180" />
          <el-table-column prop="approverRoleName" label="审批角色" width="130" />
          <el-table-column label="原因可见" width="100">
            <template #default="{ row }">{{ row.visibleReason === 1 ? '可见' : '不可见' }}</template>
          </el-table-column>
          <el-table-column label="启用" width="90">
            <template #default="{ row }">{{ row.enabled === 1 ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRule(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 统计 -->
      <el-tab-pane label="统计" name="stats">
        <div class="bar">
          <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD"
                          start-placeholder="开始日期" end-placeholder="结束日期" style="width:280px" />
          <div>
            <el-button :loading="loading" @click="loadStats">统计</el-button>
            <el-button :loading="loading" @click="onExport">导出 CSV</el-button>
          </div>
        </div>
        <el-row :gutter="16" v-if="stats">
          <el-col :span="8"><el-card shadow="never"><div class="num">{{ stats.total }}</div><div class="hint">申请总数</div></el-card></el-col>
          <el-col :span="8"><el-card shadow="never"><div class="num">{{ stats.totalDays }}</div><div class="hint">累计请假天数</div></el-card></el-col>
          <el-col :span="8"><el-card shadow="never"><div class="num">{{ stats.byType.length }}</div><div class="hint">涉及假别种类</div></el-card></el-col>
        </el-row>
        <el-row :gutter="16" style="margin-top:12px" v-if="stats">
          <el-col :span="8">
            <h4>按状态</h4>
            <el-table :data="stats.byStatus" size="small" border>
              <el-table-column prop="name" label="状态" /><el-table-column prop="count" label="数量" width="80" />
            </el-table>
          </el-col>
          <el-col :span="8">
            <h4>按假别</h4>
            <el-table :data="stats.byType" size="small" border>
              <el-table-column prop="name" label="假别" /><el-table-column prop="count" label="数量" width="80" />
            </el-table>
          </el-col>
          <el-col :span="8">
            <h4>按班级</h4>
            <el-table :data="stats.byClass" size="small" border>
              <el-table-column prop="name" label="班级" /><el-table-column prop="count" label="数量" width="80" />
            </el-table>
          </el-col>
        </el-row>
      </el-tab-pane>

      <!-- 审计日志 -->
      <el-tab-pane label="审计日志" name="audit">
        <div class="bar">
          <el-select v-model="action" placeholder="全部动作" clearable style="width:220px" @change="loadLogs">
            <el-option v-for="a in actions" :key="a" :label="auditActionLabel(a)" :value="a" />
          </el-select>
          <el-button :loading="loading" @click="loadLogs">刷新</el-button>
        </div>
        <el-table :data="logs.items" stripe v-loading="loading" size="small">
          <el-table-column label="时间" width="160">
            <template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template>
          </el-table-column>
          <el-table-column label="操作人角色" width="130">
            <template #default="{ row }">{{ roleLabel(row.operatorRoleCode) }}</template>
          </el-table-column>
          <el-table-column label="动作" width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ auditActionLabel(row.actionCode) }}</template>
          </el-table-column>
          <el-table-column prop="targetType" label="对象" width="130" />
          <el-table-column prop="targetId" label="对象ID" width="90" />
          <el-table-column label="结果" width="100">
            <template #default="{ row }">
              <el-tag :type="auditResultType(row.result)" size="small">{{ auditResultLabel(row.result) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="说明" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">{{ noteOf(row.detailJson) }}</template>
          </el-table-column>
        </el-table>
        <el-pagination class="pager" layout="total, prev, pager, next" :total="logs.total"
                       :page-size="logs.pageSize" :current-page="logs.page"
                       @current-change="(p) => { logs.page = p; loadLogs() }" />
      </el-tab-pane>
    </el-tabs>

    <!-- 范围设置 -->
    <el-dialog v-model="scopeDialog" title="设置数据范围" width="480px">
      <el-form label-width="90px" v-if="scopeRow">
        <el-form-item label="账号">{{ scopeRow.username }}（{{ scopeRow.realName }}）</el-form-item>
        <el-form-item label="班级范围">
          <el-select v-model="scopeForm.classIds" multiple clearable placeholder="不设置" style="width:100%">
            <el-option v-for="c in classes" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="学院范围">
          <el-select v-model="scopeForm.collegeIds" multiple clearable placeholder="不设置" style="width:100%">
            <el-option v-for="c in colleges" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="楼栋范围">
          <el-select v-model="scopeForm.buildings" multiple clearable placeholder="不设置（查寝人员）" style="width:100%">
            <el-option v-for="b in buildings" :key="b.building" :label="b.name" :value="b.building" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="scopeDialog = false">取消</el-button>
        <el-button type="primary" :loading="loading" @click="saveScope">保存</el-button>
      </template>
    </el-dialog>

    <!-- 规则编辑 -->
    <el-dialog v-model="ruleDialog" title="编辑审批规则" width="480px">
      <el-form label-width="110px" v-if="ruleForm.id">
        <el-form-item label="起始天数">
          <el-input-number v-model="ruleForm.minDays" :min="0" :step="1" />
          <el-checkbox v-model="ruleForm.minInc" style="margin-left:12px">含起始</el-checkbox>
        </el-form-item>
        <el-form-item label="结束天数">
          <el-input-number v-model="ruleForm.maxDays" :min="0" :step="1" placeholder="留空表示无上限" />
          <el-checkbox v-model="ruleForm.maxInc" style="margin-left:12px">含结束</el-checkbox>
        </el-form-item>
        <el-form-item label="原因可见">
          <el-switch v-model="ruleForm.visibleReason" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="ruleForm.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleDialog = false">取消</el-button>
        <el-button type="primary" :loading="loading" @click="saveRule">保存</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listArchivable, listAuditLogs, listAuditActions,
  listUsers, setUserEnabled, changeUserRole, changeUserScope, listOrg,
  listLeaveTypes, setLeaveTypeEnabled, listApprovalRules, updateApprovalRule,
  getStats, fetchExport
} from '../api/admin'
import { archiveRequest } from '../api/leave'
import { ROLE_LABELS, fmtTime, fmtMinute, roleLabel } from '../utils/format'
import { saveBlob } from '../utils/download'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const tab = ref('archivable')
const loading = ref(false)
const action = ref('')
const actions = ref([])
const userKeyword = ref('')
const range = ref([])

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

function formatDays(row) {
  if (!row.periodSlot) return row.days == null ? '—' : `${row.days} 天`
  return '0.5 天'
}

const archivable = reactive({ items: [], page: 1, pageSize: 10, total: 0 })
const archivableError = ref(false)
const logs = reactive({ items: [], page: 1, pageSize: 15, total: 0 })
const users = reactive({ items: [], page: 1, pageSize: 10, total: 0 })
const types = ref([])
const rules = ref([])
const stats = ref(null)
const classes = ref([])
const colleges = ref([])
const buildings = ref([])

// 角色选项直接取自 ROLE_LABELS：数据库里 TEACHER/DORM 也是正式角色，
// 之前手写 6 项会导致管理员无法指派教师/查寝人员，已有账号也会因选项缺失显示为空。
const roleOptions = Object.entries(ROLE_LABELS).map(([code, label]) => ({ code, label }))

/**
 * 审计动作码由后端写入，直接显示英文常量管理员看不懂。
 * 筛选下拉传的是前缀（后端按 likeRight 匹配），因此前缀也要有中文名。
 */
const AUDIT_ACTION_LABELS = {
  LEAVE_SUBMIT: '提交请假',
  LEAVE_RESUBMIT: '修改后重提',
  LEAVE_APPROVE: '审批处理',
  LEAVE_APPROVE_APPROVE: '审批通过',
  LEAVE_APPROVE_REJECT: '审批驳回',
  LEAVE_APPROVE_RETURN: '退回补充',
  LEAVE_RENEW_EXTEND: '续假延长',
  LEAVE_REVOKE: '撤销申请',
  LEAVE_ARCHIVE: '归档',
  LEAVE_EXPORT: '导出统计',
  CHECKIN_: '返校销假',
  CHECKIN_STUDENT_CONFIRMED: '学生确认返校',
  CHECKIN_COUNSELOR_VERIFIED: '辅导员核验通过',
  CHECKIN_FOLLOW_UP: '销假跟进',
  ATTACHMENT_: '附件访问',
  ATTACHMENT_UPLOAD: '上传附件',
  ATTACHMENT_DOWNLOAD: '下载附件'
}
const auditActionLabel = (code) => AUDIT_ACTION_LABELS[code] || code || '—'

const AUDIT_RESULTS = {
  SUCCESS: { label: '成功', type: 'success' },
  DENIED: { label: '拒绝', type: 'danger' },
  FAIL: { label: '失败', type: 'danger' }
}
const auditResultLabel = (result) => AUDIT_RESULTS[result]?.label || result || '—'
const auditResultType = (result) => AUDIT_RESULTS[result]?.type || 'info'

const scopeDialog = ref(false)
const scopeRow = ref(null)
const scopeForm = reactive({ classIds: [], collegeIds: [], buildings: [] })

const ruleDialog = ref(false)
const ruleForm = reactive({ id: null, minDays: 0, minInc: true, maxDays: null, maxInc: true, visibleReason: true, enabled: true })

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
  loading.value = true
  archivableError.value = false
  try {
    const res = await listArchivable({ page: archivable.page, pageSize: archivable.pageSize })
    Object.assign(archivable, res.data)
  } catch (e) {
    archivableError.value = true
  } finally { loading.value = false }
}

async function loadLogs() {
  loading.value = true
  try {
    const res = await listAuditLogs({ page: logs.page, pageSize: logs.pageSize, action: action.value || undefined })
    Object.assign(logs, res.data)
  } finally { loading.value = false }
}

async function loadUsers() {
  loading.value = true
  try {
    const res = await listUsers({ page: users.page, pageSize: users.pageSize, keyword: userKeyword.value || undefined })
    Object.assign(users, res.data)
  } finally { loading.value = false }
}

async function loadTypes() {
  loading.value = true
  try {
    const res = await listLeaveTypes()
    types.value = res.data || []
  } finally { loading.value = false }
}

async function loadRules() {
  loading.value = true
  try {
    const res = await listApprovalRules()
    rules.value = res.data || []
  } finally { loading.value = false }
}

async function loadStats() {
  loading.value = true
  try {
    const params = {}
    if (range.value?.length === 2) {
      params.from = range.value[0]
      params.to = range.value[1]
    }
    const res = await getStats(params)
    stats.value = res.data
  } finally { loading.value = false }
}

function onTabChange(name) {
  if (name === 'archivable') loadArchivable()
  if (name === 'users') loadUsers()
  if (name === 'types') loadTypes()
  if (name === 'rules') loadRules()
  if (name === 'stats') loadStats()
  if (name === 'audit') loadLogs()
}

async function onArchive(row) {
  try {
    await ElMessageBox.confirm(`确认归档申请 ${row.requestNo}？归档后只读保留。`, '归档确认', { type: 'warning' })
  } catch (e) {
    return // 用户取消
  }
  await archiveRequest(row.id)
  ElMessage.success('已归档')
  loadArchivable()
  window.dispatchEvent(new Event('badge:refresh'))
}

async function onEnabledChange(row, value) {
  await setUserEnabled(row.id, value ? 1 : 0)
  row.enabled = value ? 1 : 0
  ElMessage.success('已更新账号状态')
}

async function onRoleChange(row, roleCode) {
  await changeUserRole(row.id, roleCode)
  ElMessage.success('角色已更新')
  loadUsers()
}

async function onTypeEnabled(row, value) {
  await setLeaveTypeEnabled(row.id, value ? 1 : 0)
  row.enabled = value ? 1 : 0
  ElMessage.success('已更新假别状态')
}

function openScope(row) {
  scopeRow.value = row
  const classScopes = (row.scopes || []).filter((s) => s.type === 'CLASS')
  const collegeScopes = (row.scopes || []).filter((s) => s.type === 'COLLEGE')
  const buildingScopes = (row.scopes || []).filter((s) => s.type === 'BUILDING')
  scopeForm.classIds = classScopes.map((s) => s.classId)
  scopeForm.collegeIds = collegeScopes.map((s) => s.collegeId)
  scopeForm.buildings = buildingScopes.map((s) => s.building)
  scopeDialog.value = true
}

async function saveScope() {
  loading.value = true
  try {
    await changeUserScope(scopeRow.value.id, {
      classIds: scopeForm.classIds,
      collegeIds: scopeForm.collegeIds,
      buildings: scopeForm.buildings
    })
    ElMessage.success('数据范围已更新')
    scopeDialog.value = false
    loadUsers()
  } finally { loading.value = false }
}

function openRule(row) {
  ruleForm.id = row.id
  ruleForm.minDays = row.minDays
  ruleForm.minInc = row.minInclusive === 1
  ruleForm.maxDays = row.maxDays
  ruleForm.maxInc = row.maxInclusive === 1
  ruleForm.visibleReason = row.visibleReason === 1
  ruleForm.enabled = row.enabled === 1
  ruleDialog.value = true
}

async function saveRule() {
  loading.value = true
  try {
    await updateApprovalRule(ruleForm.id, {
      minDays: ruleForm.minDays,
      minInclusive: ruleForm.minInc ? 1 : 0,
      maxDays: ruleForm.maxDays,
      maxInclusive: ruleForm.maxInc ? 1 : 0,
      visibleReason: ruleForm.visibleReason ? 1 : 0,
      enabled: ruleForm.enabled ? 1 : 0
    })
    ElMessage.success('规则已更新（下次提交生效）')
    ruleDialog.value = false
    loadRules()
  } finally { loading.value = false }
}

async function onExport() {
  loading.value = true
  try {
    const params = {}
    if (range.value?.length === 2) {
      params.from = range.value[0]
      params.to = range.value[1]
    }
    const blob = await fetchExport(params)
    const name = `请假统计_${range.value?.[0] || '全部'}_${range.value?.[1] || '全部'}.csv`
    saveBlob(blob, name)
  } finally { loading.value = false }
}

onMounted(() => {
  // 待归档是默认 tab 的主数据，独立优先加载；组织/审计动作失败只影响弹窗与筛选，不阻塞主列表。
  loadArchivable()
  loadOrgSafe()
  loadActionsSafe()
})

async function loadOrgSafe() {
  try {
    const o = await listOrg()
    classes.value = o.data?.classes || []
    colleges.value = o.data?.colleges || []
    buildings.value = o.data?.buildings || []
  } catch (e) {
    // 组织范围读取失败：打开“设置范围”弹窗时下拉为空，不影响归档主流程。
  }
}

async function loadActionsSafe() {
  try {
    const a = await listAuditActions()
    actions.value = a.data || []
  } catch (e) {
    // 审计动作选项读取失败：筛选下拉为空，不影响审计日志列表。
  }
}
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; gap: 12px; flex-wrap: wrap; }
.hint { color: #6b7789; font-size: 12px; }
.pager { margin-top: 16px; justify-content: flex-end; }
.scope-tag { margin-right: 4px; }
.num { font-size: 26px; font-weight: 600; color: var(--app-primary); }
</style>
