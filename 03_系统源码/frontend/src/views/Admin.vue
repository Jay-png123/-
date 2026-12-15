<template>
  <div class="page-enter">
    <PageHeader title="系统管理" />

    <div class="narrow-hint">窄屏下页签和表格可左右滑动查看；「归档」「授权」等操作在当前表格的最右侧。</div>

    <el-tabs v-model="tab" class="admin-tabs" @tab-change="onTabChange">
      <!-- 待归档 -->
      <el-tab-pane label="待归档" name="archivable">
        <section class="panel">
          <div class="filterbar">
            <span class="filterbar__count">待归档 <b>{{ archivable.total }}</b> 条</span>
            <div class="filterbar__spacer" />
            <el-button :loading="loading" @click="loadArchivable">
              <el-icon><Refresh /></el-icon>刷新
            </el-button>
          </div>
          <el-table :data="archivable.items" v-loading="loading">
            <template #empty>
              <EmptyState v-if="archivableError" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
                <el-button type="primary" plain @click="loadArchivable">重新加载</el-button>
              </EmptyState>
              <EmptyState v-else icon="FolderOpened" title="暂无待归档申请" desc="已结束且销假完成的申请会在这里等待归档。" />
            </template>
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
            <el-table-column label="操作" width="100" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="onArchive(row)">归档</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="archivable.total > 0" layout="total, prev, pager, next" :total="archivable.total"
                         :page-size="archivable.pageSize" :current-page="archivable.page"
                         @current-change="(p) => { archivable.page = p; loadArchivable() }" />
        </section>
      </el-tab-pane>

      <!-- 账号 -->
      <el-tab-pane label="账号与授权" name="users">
        <section class="panel">
          <div class="filterbar">
            <el-input v-model="userKeyword" placeholder="按账号或姓名搜索" clearable style="width:240px"
                      @keyup.enter="searchUsers" @clear="searchUsers">
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button :loading="loading" @click="searchUsers">查询</el-button>
            <div class="filterbar__spacer" />
            <span class="filterbar__count">共 <b>{{ users.total }}</b> 个账号</span>
          </div>
          <el-table :data="users.items" v-loading="loading">
            <template #empty><EmptyState icon="User" title="暂无账号" /></template>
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
                <el-tag v-for="(s, i) in row.scopes" :key="i" size="small" class="scope-tag">{{ s.name }}</el-tag>
                <span v-if="!row.scopes.length" class="ui-meta">未设置</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-switch :model-value="row.enabled === 1" @change="(v) => onEnabledChange(row, v)" />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openScope(row)">设置范围</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="users.total > 0" layout="total, prev, pager, next" :total="users.total"
                         :page-size="users.pageSize" :current-page="users.page"
                         @current-change="(p) => { users.page = p; loadUsers() }" />
        </section>
      </el-tab-pane>

      <!-- 假别 -->
      <el-tab-pane label="假别" name="types">
        <section class="panel">
          <div class="filterbar">
            <span class="filterbar__desc">假别停用后不再出现在新建请假页，历史单据不受影响。</span>
          </div>
          <el-table :data="types" v-loading="loading">
            <el-table-column prop="code" label="编码" width="180" />
            <el-table-column prop="name" label="名称" width="140" />
            <el-table-column label="是否需附件" width="140">
              <template #default="{ row }">{{ row.needAttachment === 1 ? '需要' : '不需要' }}</template>
            </el-table-column>
            <el-table-column label="启用" width="120">
              <template #default="{ row }">
                <el-switch :model-value="row.enabled === 1" @change="(v) => onTypeEnabled(row, v)" />
              </template>
            </el-table-column>
          </el-table>
        </section>
      </el-tab-pane>

      <!-- 审批规则 -->
      <el-tab-pane label="审批规则" name="rules">
        <section class="panel">
          <div class="filterbar">
            <span class="filterbar__desc">规则按请假天数区间匹配审批层级，修改后对新提交的申请生效。</span>
            <div class="filterbar__spacer" />
            <el-button :loading="loading" @click="loadRules">
              <el-icon><Refresh /></el-icon>刷新
            </el-button>
          </div>
          <el-table :data="rules" v-loading="loading">
            <el-table-column prop="ruleSetVersion" label="版本" width="80" />
            <el-table-column label="天数区间" width="180">
              <template #default="{ row }">
                {{ row.minInclusive === 1 ? '≥' : '>' }} {{ row.minDays }}
                <span v-if="row.maxDays != null"> ~ {{ row.maxInclusive === 1 ? '≤' : '<' }} {{ row.maxDays }}</span>
                <span v-else> 以上</span>
              </template>
            </el-table-column>
            <el-table-column prop="routeKind" label="路由类型" width="180" />
            <el-table-column prop="approverRoleName" label="审批角色" width="140" />
            <el-table-column label="原因可见" width="110">
              <template #default="{ row }">{{ row.visibleReason === 1 ? '可见' : '不可见' }}</template>
            </el-table-column>
            <el-table-column label="启用" width="90">
              <template #default="{ row }">{{ row.enabled === 1 ? '是' : '否' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="90" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openRule(row)">编辑</el-button>
              </template>
            </el-table-column>
          </el-table>
        </section>
      </el-tab-pane>

      <!-- 统计 -->
      <el-tab-pane label="统计" name="stats">
        <div class="stack">
          <div class="filterbar filterbar--plain">
            <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD"
                            start-placeholder="开始日期" end-placeholder="结束日期" style="width:260px" />
            <el-button :loading="loading" type="primary" plain @click="loadStats">统计</el-button>
            <el-button :loading="loading" :disabled="!appliedStats || statsDirty" @click="onExport">导出 CSV</el-button>
          </div>

          <template v-if="stats">
            <MetricStrip :items="statMetrics" :columns="3" />

            <div class="stat-grid">
              <section class="panel">
                <header class="panel__head panel__head--plain">
                  <div class="panel__title">按状态</div>
                </header>
                <el-table :data="stats.byStatus" size="small">
                  <el-table-column label="状态">
                    <template #default="{ row }">{{ statusName(row.name) }}</template>
                  </el-table-column>
                  <el-table-column prop="count" label="数量" width="80" align="right" />
                </el-table>
              </section>
              <section class="panel">
                <header class="panel__head panel__head--plain">
                  <div class="panel__title">按假别</div>
                </header>
                <el-table :data="stats.byType" size="small">
                  <el-table-column prop="name" label="假别" />
                  <el-table-column prop="count" label="数量" width="80" align="right" />
                </el-table>
              </section>
              <section class="panel">
                <header class="panel__head panel__head--plain">
                  <div class="panel__title">按班级</div>
                </header>
                <el-table :data="stats.byClass" size="small">
                  <el-table-column prop="name" label="班级" />
                  <el-table-column prop="count" label="数量" width="80" align="right" />
                </el-table>
              </section>
            </div>
          </template>
          <div v-else class="panel">
            <EmptyState icon="DataAnalysis" title="还没有统计数据" desc="选择日期区间后点击「统计」生成汇总。" />
          </div>
        </div>
      </el-tab-pane>

      <!-- 审计日志 -->
      <el-tab-pane label="审计日志" name="audit">
        <section class="panel">
          <div class="filterbar">
            <el-select v-model="action" placeholder="全部动作" clearable style="width:220px" @change="searchLogs">
              <el-option v-for="a in actions" :key="a" :label="auditActionLabel(a)" :value="a" />
            </el-select>
            <el-button :loading="loading" @click="loadLogs">
              <el-icon><Refresh /></el-icon>刷新
            </el-button>
            <div class="filterbar__spacer" />
            <span class="filterbar__count">共 <b>{{ logs.total }}</b> 条</span>
          </div>
          <el-table :data="logs.items" v-loading="loading">
            <template #empty><EmptyState icon="Document" title="暂无审计记录" /></template>
            <el-table-column label="时间" width="160">
              <template #default="{ row }">{{ fmtTime(row.occurredAt) }}</template>
            </el-table-column>
            <el-table-column label="操作人" min-width="180">
              <template #default="{ row }">
                <div class="audit-op">
                  <span class="audit-op__name">{{ row.operatorName || row.operatorUsername || (row.operatorId ? 'ID ' + row.operatorId : '—') }}</span>
                  <span class="audit-op__meta">
                    <template v-if="row.operatorUsername && row.operatorName">{{ row.operatorUsername }} · </template>
                    {{ roleLabel(row.operatorRoleCode) }}
                  </span>
                </div>
              </template>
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
          <el-pagination v-if="logs.total > 0" layout="total, prev, pager, next" :total="logs.total"
                         :page-size="logs.pageSize" :current-page="logs.page"
                         @current-change="(p) => { logs.page = p; loadLogs() }" />
        </section>
      </el-tab-pane>
    </el-tabs>

    <!-- 范围设置 -->
    <el-dialog v-model="scopeDialog" title="设置数据范围" width="480px">
      <el-form label-width="88px" v-if="scopeRow">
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
    <el-dialog v-model="ruleDialog" title="编辑审批规则" width="460px">
      <el-form label-width="104px" v-if="ruleForm.id">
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
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listArchivable, listAuditLogs, listAuditActions,
  listUsers, setUserEnabled, changeUserRole, changeUserScope, listOrg,
  listLeaveTypes, setLeaveTypeEnabled, listApprovalRules, updateApprovalRule,
  getStats, fetchExport
} from '../api/admin'
import { archiveRequest } from '../api/leave'
import { ROLE_LABELS, fmtTime, roleLabel } from '../utils/format'
import { requestStatusLabel } from '../utils/leaveStatus'
import { saveBlob } from '../utils/download'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays } from '../utils/leaveDays'
import EmptyState from '../components/EmptyState.vue'
import MetricStrip from '../components/MetricStrip.vue'

const tab = ref('archivable')
const loading = ref(false)
const action = ref('')
const actions = ref([])
const userKeyword = ref('')
const range = ref([])

function slotText(row) { return formatLeaveRange(row) }

/** 统计页按状态分组返回原始状态码，展示统一走状态字典，避免页面出现 ON_LEAVE 之类的英文码。 */
const statusName = (code) => requestStatusLabel(code)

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

/** 统计页指标条：三项汇总，替代原来三张并排小卡。 */
const statMetrics = computed(() => [
  { key: 'total', label: '申请总数', value: stats.value?.total ?? 0, tone: 'brand', hint: '所选区间内提交的申请' },
  { key: 'days', label: '累计请假天数', value: stats.value?.totalDays ?? 0, unit: '天', tone: 'violet', hint: '按落库天数汇总' },
  { key: 'types', label: '涉及假别', value: stats.value?.byType?.length ?? 0, unit: '种', tone: 'success', hint: '按假别去重统计' }
])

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
  LEAVE_APPROVE_: '审批处理',
  LEAVE_APPROVE_APPROVE: '审批通过',
  LEAVE_APPROVE_REJECT: '审批驳回',
  LEAVE_APPROVE_RETURN: '退回补充',
  LEAVE_RENEW_EXTEND: '续假延长',
  LEAVE_REVOKE: '撤销申请',
  LEAVE_ARCHIVE: '归档',
  LEAVE_EXPORT: '导出统计',
  LEAVE_AUTO_FINISH: '自动办结',
  CHECKIN_: '返校销假',
  CHECKIN_STUDENT_CONFIRMED: '学生确认返校',
  CHECKIN_COUNSELOR_VERIFIED: '辅导员核验通过',
  CHECKIN_FOLLOW_UP: '销假跟进',
  CHECKIN_ON_BEHALF: '代登记返校',
  CHECKIN_OVERDUE_REVIEW: '逾期销假核实',
  ATTACHMENT_: '附件访问',
  ATTACHMENT_UPLOAD: '上传附件',
  ATTACHMENT_DOWNLOAD: '下载附件',
  SCOPE_CLASS_VIEW: '查看班级信息',
  SCOPE_STUDENT_VIEW: '查看学生明细',
  SCOPE_MONTH_VIEW: '查看月度台账',
  REASON_SIMILAR_VIEW: '查看相似申请',
  DORM_ROSTER_VIEW: '查调查寝名册',
  STATS_ACCESS: '访问统计',
  STATS_STUDENT_VIEW: '查看统计学生明细'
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

function searchLogs() { logs.page = 1; loadLogs() }
function searchUsers() { users.page = 1; loadUsers() }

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

const appliedStats = ref(null)
const statsDirty = computed(() => !!appliedStats.value && (appliedStats.value.from !== range.value?.[0] || appliedStats.value.to !== range.value?.[1]))

async function loadStats() {
  loading.value = true
  appliedStats.value = null
  try {
    const params = {}
    if (range.value?.length === 2) {
      params.from = range.value[0]
      params.to = range.value[1]
    }
    const res = await getStats(params)
    stats.value = res.data
    appliedStats.value = params
  } catch {
    stats.value = null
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
  if (!roleCode || roleCode === row.roles?.[0]) return
  const from = roleLabel(row.roles?.[0])
  const to = roleLabel(roleCode)
  try {
    // 角色变更会立刻改变该账号能看到的范围与可执行的动作，需二次确认
    await ElMessageBox.confirm(
      `将「${row.realName || row.username}」的角色由 ${from} 改为 ${to}？变更立即生效，原有数据范围可能需要重新设置。`,
      '确认变更角色',
      { type: 'warning', confirmButtonText: '确认变更', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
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
  if (loading.value || statsDirty.value || !appliedStats.value) return
  const query = appliedStats.value
  loading.value = true
  try {
    const blob = await fetchExport(query)
    saveBlob(blob, `请假统计_${query.from || '全部'}_${query.to || '全部'}.csv`)
  } catch { /* 请求层已提示失败。 */ }
  finally { loading.value = false }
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
.admin-tabs :deep(.el-tabs__header) { margin-bottom: 16px; }
.admin-tabs :deep(.el-tabs__nav-wrap::after) { background: var(--line); }
.admin-tabs :deep(.el-tabs__item) { padding: 0 14px; }
.admin-tabs :deep(.el-tabs__item:first-child) { padding-left: 0; }

.filterbar__desc { font-size: 13px; color: var(--ink-500); }
.scope-tag { margin-right: 4px; }
.stat-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }

@media (max-width: 1100px) {
  .stat-grid { grid-template-columns: 1fr; }
}

/* 窄屏：页签与表格都可能超出可视宽度，必须给出可滑动的容器和文字提示，
   否则“统计/审计日志”页签和“归档”操作列会像消失一样。 */
.narrow-hint {
  display: none;
  margin: 0 0 12px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 12.5px;
  line-height: 1.5;
}
@media (max-width: 768px) {
  .narrow-hint { display: block; }
  .admin-tabs :deep(.el-tabs__nav-scroll) { overflow-x: auto; }
  .admin-tabs :deep(.el-tabs__nav) { white-space: nowrap; }
  .admin-tabs :deep(.el-table .el-scrollbar__wrap) { overflow-x: auto; }
  .admin-tabs :deep(.el-table__body-wrapper) { overflow-x: auto; }
  .admin-tabs :deep(.el-table__fixed-right) { box-shadow: -6px 0 12px rgba(15, 23, 42, .08); }
}

.audit-op { display: flex; flex-direction: column; line-height: 1.35; }
.audit-op__name { font-size: 13.5px; font-weight: 600; color: var(--ink-800); }
.audit-op__meta { font-size: 12px; color: var(--ink-400); }
</style>
