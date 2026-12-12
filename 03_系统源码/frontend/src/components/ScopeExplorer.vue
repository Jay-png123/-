<template>
  <div class="master">
    <!-- 左：组织层级（学院 → 专业 → 班级），点任一节点即把右表切到该范围 -->
    <section class="panel tree-panel">
      <header class="panel__head">
        <div>
          <div class="panel__title">{{ treeTitle }}</div>
          <div class="panel__desc">{{ scopeText }}</div>
        </div>
        <div class="panel__actions">
          <el-date-picker v-model="localDate" type="date" value-format="YYYY-MM-DD"
                          placeholder="选择日期" style="width:150px" @change="onDateChange" />
        </div>
      </header>

      <div class="filterbar filterbar--stack">
        <el-segmented v-model="level" :options="levelOptions" size="small" @change="onLevelChange" />
        <el-input v-model="keyword" placeholder="姓名 / 学号" clearable @change="loadStudents">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
      </div>

      <div v-loading="loading" class="entity-list">
        <EmptyState v-if="!loading && !nodes.length" icon="Files" title="没有可下钻的节点"
                    desc="当前数据范围为空，请联系管理员配置授权范围。" />

        <button
          v-for="n in nodes"
          :key="n.key"
          type="button"
          class="entity"
          :class="{ 'is-active': n.key === activeKey }"
          @click="select(n)"
        >
          <span class="entity__main">
            <span class="entity__name">{{ n.name }}</span>
            <span class="entity__meta">{{ n.meta }}</span>
            <span class="entity__stats">
              <span>在册 {{ n.studentCount }}</span>
              <span class="is-warning">在假 {{ n.onLeaveCount }}</span>
              <span class="is-brand">待审 {{ n.pendingCount }}</span>
            </span>
          </span>
          <el-icon class="entity__go"><ArrowRight /></el-icon>
        </button>
      </div>
    </section>

    <!-- 右：所选范围内的学生明细 -->
    <section class="panel roster">
      <header class="panel__head">
        <div>
          <div class="panel__title">{{ currentTitle }}</div>
          <div class="panel__desc">
            在册 {{ summary.studentCount }} · 在假 {{ summary.onLeave }} · 待审 {{ summary.pending }}
            <span v-if="keyword.trim()" class="matched">· 命中 {{ summary.matched }} 人</span>
          </div>
        </div>
        <div class="panel__actions">
          <el-button link type="primary" :loading="studentsLoading" @click="reloadAll">刷新</el-button>
        </div>
      </header>

      <el-table :data="students" v-loading="studentsLoading" @row-click="onRowClick"
                :row-class-name="() => canDrillStudent ? 'is-clickable' : ''">
        <template #empty>
          <EmptyState v-if="!studentsLoading" icon="User" title="当前范围内没有学生" />
        </template>
        <el-table-column label="学生" min-width="116">
          <template #default="{ row }">
            <div class="student-cell">
              <span class="student-name">{{ row.name }}</span>
              <!-- 个人视角入口放进学生列，避免为它单开一列把表格挤到横向滚动 -->
              <el-button v-if="canDrillStudent" link type="primary" class="person-btn"
                         @click.stop="openStudent(row)">个人</el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="studentNo" label="学号" width="112" />
        <el-table-column prop="className" label="班级" min-width="140" />
        <el-table-column label="状态" width="84">
          <template #default="{ row }">
            <el-tag size="small" :type="statusType(row.leaveStatus)">{{ statusLabel(row.leaveStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="typeName" label="假别" width="72" />
        <el-table-column label="请假时段" min-width="132">
          <template #default="{ row }">{{ slotText(row) }}</template>
        </el-table-column>
        <el-table-column label="时长" width="60">
          <template #default="{ row }">{{ formatDays(row) }}</template>
        </el-table-column>
        <el-table-column prop="requestNo" label="单号" min-width="110" show-overflow-tooltip />
      </el-table>
    </section>

    <!-- 个人视角：该生的请假记录（只有可下钻到个人的岗位才提供） -->
    <el-drawer v-model="studentDrawer" size="520px" :with-header="false" class="student-drawer">
      <template v-if="studentRow">
        <header class="student-head">
          <el-avatar :size="40" class="head-avatar">{{ (studentRow.name || '?').slice(0, 1) }}</el-avatar>
          <div class="head-main">
            <div class="head-name">{{ studentRow.name }}</div>
            <div class="head-meta">{{ studentRow.studentNo }} · {{ studentRow.className || '—' }}</div>
          </div>
          <button class="head-close" type="button" aria-label="关闭" @click="studentDrawer = false">
            <el-icon><Close /></el-icon>
          </button>
        </header>
        <div class="student-body">
          <el-table :data="studentLeaves" v-loading="studentLoading" size="small">
            <template #empty>
              <EmptyState icon="Document" title="没有请假记录" />
            </template>
            <el-table-column prop="typeName" label="假别" width="82" />
            <el-table-column label="时段" min-width="180">
              <template #default="{ row }">{{ slotText(row) }}</template>
            </el-table-column>
            <el-table-column label="时长" width="72">
              <template #default="{ row }">{{ row.days != null ? row.days + ' 天' : '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="94">
              <template #default="{ row }"><StatusTag :status="row.status" size="small" /></template>
            </el-table-column>
            <el-table-column prop="requestNo" label="单号" min-width="150" show-overflow-tooltip />
          </el-table>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
/**
 * 组织下钻组件：学院 → 专业 → 班级三级导航 + 学生明细表 +（可选）个人视角。
 *
 * <p>班级名册与考勤查询共用这一份实现，两个页面的可见范围、组织层级与计数口径
 * 完全一致；后端也只保留一套解析（/api/scope/tree、/api/scope/students）。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { scopeTree, scopeStudents, scopeStudentLeaves } from '../api/scope'
import { nowInput } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays as formatLeaveDays } from '../utils/leaveDays'
import EmptyState from './EmptyState.vue'
import StatusTag from './StatusTag.vue'

const props = defineProps({
  /** 统计日期（yyyy-MM-dd），由页面持有以便与其它筛选联动 */
  date: { type: String, default: '' },
  /** 左栏标题 */
  treeTitle: { type: String, default: '职责范围' },
  /** 右栏标题（未选具体节点时显示） */
  rosterTitle: { type: String, default: '学生明细' },
  /** 班级节点是否展示辅导员 */
  showCounselor: { type: Boolean, default: true }
})

const emit = defineEmits(['update:date', 'ready'])

const localDate = ref(props.date || nowInput().slice(0, 10))
const level = ref('ALL')
const keyword = ref('')
const tree = ref({ colleges: [], scopeLevel: 'COLLEGE', viewLevel: 'CLASS' })
const loading = ref(false)
const studentsLoading = ref(false)
const students = ref([])
const summary = ref({ studentCount: 0, onLeave: 0, pending: 0, matched: 0 })
const activeKey = ref('ALL')

const studentDrawer = ref(false)
const studentRow = ref(null)
const studentLeaves = ref([])
const studentLoading = ref(false)

const statusLabel = (s) => ({ ON_LEAVE: '请假中', PENDING: '待审批', NONE: '在校' }[s] || '—')
const statusType = (s) => ({ ON_LEAVE: 'warning', PENDING: 'danger', NONE: 'success' }[s] || 'info')

function slotText(row) { return formatLeaveRange(row) }

function formatDays(row) {
  if (row.leaveStatus !== 'ON_LEAVE') return '—'
  return formatLeaveDays(row)
}

/** 可下钻到个人层级的岗位（院长 / 党政联席会 / 管理员 / 考勤岗）才提供个人视角。 */
const canDrillStudent = computed(() => tree.value.viewLevel === 'STUDENT')

/** 可选层级：班级级岗位只有班级，学院级岗位到专业，全校/个人级岗位到班级。 */
const levelOptions = computed(() => {
  const opts = [{ label: '全部', value: 'ALL' }]
  const hasCollege = tree.value.colleges?.length > 0
  if (hasCollege) opts.push({ label: '学院', value: 'COLLEGE' })
  const hasMajor = tree.value.colleges?.some((c) => c.majors?.length)
  if (hasMajor) opts.push({ label: '专业', value: 'MAJOR' })
  const hasClass = tree.value.colleges?.some((c) => c.majors?.some((m) => m.classes?.length))
  if (hasClass) opts.push({ label: '班级', value: 'CLASS' })
  return opts
})

/** 当前层级下的节点列表（把树拍平成一层）。 */
const nodes = computed(() => {
  const colleges = tree.value.colleges || []
  if (level.value === 'COLLEGE') {
    return colleges.map((c) => ({
      key: `college:${c.collegeId}`,
      name: c.name,
      meta: `${c.classCount} 个班级 · ${c.studentCount} 人`,
      studentCount: c.studentCount,
      onLeaveCount: c.onLeaveCount,
      pendingCount: c.pendingCount,
      collegeId: c.collegeId
    }))
  }
  if (level.value === 'MAJOR') {
    const out = []
    for (const c of colleges) {
      for (const m of c.majors || []) {
        out.push({
          key: `major:${m.majorId}`,
          name: m.name,
          meta: `${c.name} · ${m.classCount} 个班级`,
          studentCount: m.studentCount,
          onLeaveCount: m.onLeaveCount,
          pendingCount: m.pendingCount,
          collegeId: m.collegeId,
          majorId: m.majorId
        })
      }
    }
    return out
  }
  if (level.value === 'CLASS') {
    const out = []
    for (const c of colleges) {
      for (const m of c.majors || []) {
        for (const k of m.classes || []) {
          out.push({
            key: `class:${k.classId}`,
            name: k.name,
            meta: `${k.grade || ''}${props.showCounselor && k.counselorName ? ' · 辅导员 ' + k.counselorName : ''}`,
            studentCount: k.studentCount,
            onLeaveCount: k.onLeaveCount,
            pendingCount: k.pendingCount,
            collegeId: k.collegeId,
            majorId: k.majorId,
            classId: k.classId
          })
        }
      }
    }
    return out
  }
  // ALL：直接用学院汇总，最上面一行
  const total = colleges.reduce(
    (acc, c) => ({
      studentCount: acc.studentCount + c.studentCount,
      onLeaveCount: acc.onLeaveCount + c.onLeaveCount,
      pendingCount: acc.pendingCount + c.pendingCount
    }),
    { studentCount: 0, onLeaveCount: 0, pendingCount: 0 }
  )
  const classCount = colleges.reduce((n, c) => n + (c.classCount || 0), 0)
  return [{
    key: 'ALL',
    name: '全部可见范围',
    meta: `${colleges.length} 个学院 · ${classCount} 个班级`,
    studentCount: total.studentCount,
    onLeaveCount: total.onLeaveCount,
    pendingCount: total.pendingCount
  }]
})

/** 范围口径一句话说明：让人知道"我能看到哪一层"。 */
const scopeText = computed(() => {
  const colleges = tree.value.colleges || []
  const classCount = colleges.reduce((n, c) => n + (c.classCount || 0), 0)
  const studentCount = colleges.reduce((n, c) => n + (c.studentCount || 0), 0)
  const scope = tree.value.scopeLevel === 'ALL' ? '全校'
    : tree.value.scopeLevel === 'COLLEGE' ? '学院级' : '班级级'
  return `${scope} · ${classCount} 个班级 · ${studentCount} 名学生`
})

const currentTitle = computed(() => {
  const node = nodes.value.find((n) => n.key === activeKey.value)
  return node ? node.name : props.rosterTitle
})

let treeSeq = 0
let studentSeq = 0

async function loadTree() {
  loading.value = true
  const seq = ++treeSeq
  try {
    const res = await scopeTree({ date: localDate.value })
    if (seq !== treeSeq) return
    tree.value = res.data || { colleges: [], scopeLevel: 'COLLEGE', viewLevel: 'CLASS' }
    // 层级切换后若当前选中节点已不在新层级，退回"全部"
    if (!nodes.value.some((n) => n.key === activeKey.value)) {
      activeKey.value = 'ALL'
    }
    emit('ready', tree.value)
  } catch (e) {
    if (seq === treeSeq) tree.value = { colleges: [], scopeLevel: 'COLLEGE', viewLevel: 'CLASS' }
  } finally {
    if (seq === treeSeq) loading.value = false
  }
}

async function loadStudents() {
  studentsLoading.value = true
  const seq = ++studentSeq
  const node = nodes.value.find((n) => n.key === activeKey.value) || {}
  try {
    const res = await scopeStudents({
      collegeId: node.collegeId || undefined,
      majorId: node.majorId || undefined,
      classId: node.classId || undefined,
      date: localDate.value,
      keyword: keyword.value.trim() || undefined
    })
    if (seq !== studentSeq) return
    students.value = res.data?.students || []
    summary.value = res.data?.summary || { studentCount: 0, onLeave: 0, pending: 0, matched: 0 }
  } catch (e) {
    if (seq === studentSeq) {
      students.value = []
      summary.value = { studentCount: 0, onLeave: 0, pending: 0, matched: 0 }
    }
  } finally {
    if (seq === studentSeq) studentsLoading.value = false
  }
}

function select(node) {
  activeKey.value = node.key
  loadStudents()
}

function onLevelChange() {
  activeKey.value = 'ALL'
  loadStudents()
}

function onDateChange(value) {
  if (!value) return
  emit('update:date', value)
  reloadAll()
}

function reloadAll() {
  loadTree()
  loadStudents()
}

async function openStudent(row) {
  studentRow.value = row
  studentLeaves.value = []
  studentDrawer.value = true
  studentLoading.value = true
  try {
    const res = await scopeStudentLeaves(row.studentId, { limit: 20 })
    studentLeaves.value = res.data?.items || []
  } catch (e) {
    ElMessage.error('个人请假记录加载失败')
  } finally {
    studentLoading.value = false
  }
}

function onRowClick(row) {
  if (canDrillStudent.value) openStudent(row)
}

watch(() => props.date, (v) => {
  if (v && v !== localDate.value) {
    localDate.value = v
    reloadAll()
  }
})

onMounted(() => {
  loadTree()
  loadStudents()
})
</script>

<style scoped>
.master {
  display: grid;
  grid-template-columns: 288px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.filterbar--stack { flex-direction: column; align-items: stretch; gap: 8px; }

.entity-list { max-height: 620px; overflow-y: auto; }
.entity {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 12px 16px;
  border: 0;
  border-top: 1px solid var(--line-light);
  background: transparent;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  transition: background var(--dur) var(--ease);
}
.entity:first-child { border-top: none; }
.entity:hover { background: var(--bg-subtle); }
.entity.is-active { background: var(--brand-50); }
.entity.is-active .entity__name { color: var(--brand-700); }
.entity__main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; }
.entity__name { font-size: 13.5px; font-weight: 650; color: var(--ink-800); }
.entity__meta { font-size: 12px; color: var(--ink-500); }
.entity__stats { display: flex; gap: 10px; font-size: 12px; color: var(--ink-500); margin-top: 2px; }
.entity__stats .is-warning { color: var(--warning); }
.entity__stats .is-brand { color: var(--brand-600); }
.entity__go { color: var(--ink-300); font-size: 13px; flex: none; }
.entity.is-active .entity__go { color: var(--brand-500); }

.roster { min-width: 0; }
.matched { color: var(--brand-600); }

/* 学生列：姓名 + 个人视角入口 */
.student-cell { display: flex; align-items: center; gap: 8px; }
.student-name { white-space: nowrap; }
.person-btn { margin-left: auto; padding: 0; font-size: 12.5px; }

/* 名册字号：全局表格 13px 偏小，这里放大到 14px 并加高行高 */
.roster :deep(.el-table) { font-size: 14px; }
.roster :deep(.el-table th.el-table__cell) { font-size: 12.5px; }
.roster :deep(.el-table .el-table__cell) { padding: 13px 0; }
.roster :deep(.el-table .cell) { line-height: 1.6; }
.roster :deep(.is-clickable) { cursor: pointer; }

/* 个人抽屉 */
.student-drawer :deep(.el-drawer__body) { padding: 0; display: flex; flex-direction: column; }
.student-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 22px;
  border-bottom: 1px solid var(--line-light);
  flex: none;
}
.head-avatar { background: var(--brand-gradient); color: #fff; font-weight: 600; font-size: 15px; flex: none; }
.head-main { flex: 1; min-width: 0; }
.head-name { font-size: 16px; font-weight: 650; color: var(--ink-900); }
.head-meta { font-size: 12.5px; color: var(--ink-500); margin-top: 2px; }
.head-close {
  width: 30px; height: 30px;
  border: 1px solid var(--line); border-radius: 8px; background: var(--surface);
  color: var(--ink-500); cursor: pointer; display: flex; align-items: center; justify-content: center; flex: none;
}
.head-close:hover { background: var(--bg-hover); color: var(--ink-900); }
.student-body { flex: 1; overflow-y: auto; padding: 16px 20px 24px; }

@media (max-width: 1024px) {
  .master { grid-template-columns: 1fr; }
  .entity-list { max-height: 300px; }
}
</style>
