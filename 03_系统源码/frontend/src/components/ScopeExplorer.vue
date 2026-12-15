<template>
  <!--
    班级名册：学生平铺列表 + 顶部组织范围筛选（学院 / 专业 / 班级）。

    表格一行一人，归属班级单独成列；不再按学院 → 专业 → 班级折叠成树，
    也不再提供行内"查看 / 查看本班"入口。范围筛选由顶部三个下拉承担，
    顶部指标条始终跟着当前焦点走，数字口径和表格内容保持一致。
  -->
  <div class="roster">
    <!-- 指标条：当前范围内的三个关键数字（唯一的数字出口） -->
    <MetricStrip :items="metrics" :columns="3" />

    <section class="panel roster__panel">
      <!-- 工具栏：常用操作集中一处；状态/搜索为主行，组织范围收进第二行 -->
      <div class="filterbar roster__filterbar">
        <el-segmented v-if="!isMajorLevel" v-model="statusFilter" :options="statusOptions" class="roster__seg" />
        <el-input v-if="!isMajorLevel" v-model="keyword" class="roster__search" placeholder="搜索姓名 / 学号 / 班级" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <span v-if="filtering && !isMajorLevel" class="roster__hit">命中 <b>{{ matchedCount }}</b> 人</span>
        <span class="filterbar__spacer" />
        <el-date-picker v-model="localDate" type="date" value-format="YYYY-MM-DD"
                        placeholder="统计日期" style="width: 150px" @change="onDateChange" />
      </div>

      <!-- 范围行：学院 / 专业 / 班级 三级级联筛选，与主筛选分开，避免一行控件权重雷同 -->
      <div class="scope-filter">
        <el-select
          v-model="selectedCollege"
          class="roster__sel roster__sel--college"
          placeholder="全部学院"
          popper-class="roster-dropdown"
          clearable
          filterable
          @change="onCollegeChange"
        >
          <el-option v-for="c in collegeOptions" :key="c.value" :label="c.label" :value="c.orgId" />
        </el-select>
        <el-select
          v-model="selectedMajor"
          class="roster__sel roster__sel--major"
          placeholder="全部专业"
          popper-class="roster-dropdown"
          clearable
          filterable
          @change="onMajorChange"
        >
          <el-option v-for="m in majorOptions" :key="m.value" :label="m.label" :value="m.orgId" />
        </el-select>
        <el-select
          v-if="!isMajorLevel"
          v-model="selectedClass"
          class="roster__sel roster__sel--class"
          placeholder="全部班级"
          popper-class="roster-dropdown"
          clearable
          filterable
          @change="onClassChange"
        >
          <el-option v-for="k in classOptions" :key="k.value" :label="k.label" :value="k.orgId">
            <span class="opt-name">{{ k.name }}</span>
            <span class="opt-count">{{ k.count }} 人</span>
          </el-option>
        </el-select>
      </div>

      <!-- 位置条：明细视图是面包屑（可逐级回退），组织视图是职责口径 -->
      <div class="scope-line">
        <template v-if="focus">
          <span class="scope-line__tag">当前范围</span>
          <button type="button" class="crumb" @click="focusRoot">全部班级</button>
          <template v-for="(p, i) in focus.path" :key="p.value">
            <span class="crumb__sep">›</span>
            <button
              type="button"
              class="crumb"
              :class="{ 'is-current': i === focus.path.length - 1 }"
              @click="focusNode(p)"
            >{{ p.name }}</button>
          </template>
          <span class="scope-line__hint">{{ scopeDetail }}</span>
        </template>
        <template v-else>
          <span class="scope-line__tag">职责范围</span>
          <span class="scope-line__text">{{ scopeText }}</span>
          <span v-if="isMajorLevel" class="scope-line__hint">
            本岗位层级止于专业：名册只提供专业汇总，不展示学生个人请假明细
          </span>
        </template>
        <span class="scope-line__spacer" />
        <el-button link type="primary" :loading="loading" @click="load">刷新</el-button>
      </div>

      <!-- 学院分管领导：止于专业的汇总表，不下发学生个人请假明细 -->
      <el-table
        v-if="isMajorLevel"
        :data="visibleMajorRows"
        v-loading="loading"
        :max-height="tableHeight"
        row-key="majorId"
      >
        <template #empty>
          <EmptyState v-if="!loading && loadError" icon="WarningFilled" title="名册加载失败">
            <el-button @click="load">重试</el-button>
          </EmptyState>
          <EmptyState v-else-if="!loading" icon="OfficeBuilding" title="当前范围内没有专业数据" />
        </template>
        <el-table-column prop="majorName" label="专业" min-width="220" />
        <el-table-column prop="classCount" label="班级数" width="100" />
        <el-table-column prop="studentCount" label="在册学生" width="120" />
        <el-table-column prop="onLeave" label="当前在假" width="120" />
        <el-table-column prop="pending" label="审批中学生" width="130" />
      </el-table>

      <!-- 学生平铺列表：一行一人，归属班级单独成列 -->
      <el-table
        v-else
        :data="visibleRows"
        v-loading="loading"
        :max-height="tableHeight"
        row-key="rowId"
        :row-class-name="rowClass"
      >
        <template #empty>
          <EmptyState v-if="!loading && loadError" icon="WarningFilled" title="名册加载失败">
            <el-button @click="load">重试</el-button>
          </EmptyState>
          <EmptyState v-else-if="!loading" icon="User" :title="emptyTitle" />
        </template>

        <!-- 姓名 / 学号列：学生平铺，不再按学院→专业→班级折叠成树 -->
        <el-table-column label="姓名 / 学号" :min-width="narrow ? 180 : 240">
          <template #default="{ row }">
            <div class="tree">
              <span class="tree__name is-STUDENT">{{ row.name }}</span>
              <span v-if="row.student.studentNo && !narrow" class="tree__no">
                {{ row.student.studentNo }}
              </span>
              <el-button
                v-if="canDrillStudent"
                link
                type="primary"
                class="tree__person"
                @click.stop="openStudent(row.student)"
              >个人</el-button>
            </div>
          </template>
        </el-table-column>

        <!-- 班级列：平铺视图下归属班级直接成列，跨班筛选时也能看出某人属于哪个班 -->
        <el-table-column v-if="!narrow" label="班级" :min-width="180">
          <template #default="{ row }">
            <span v-if="row.student.className" class="tree__class">{{ row.student.className }}</span>
            <span v-else class="org-stat__meta">—</span>
          </template>
        </el-table-column>

        <!-- 状态与请假：这两样东西总是要一起读，拆成两列中间会空出一大片 -->
        <el-table-column label="状态与请假" :min-width="narrow ? 200 : 300">
          <template #default="{ row }">
            <!-- 学生行：状态标签 + 假别时长 + 时段 -->
            <div class="leave-cell">
              <div class="leave-cell__head">
                <StatusTag
                  :status="row.student.leaveStatus"
                  :label="statusLabel(row.student.leaveStatus)"
                  :tone="statusTone(row.student.leaveStatus)"
                  size="small"
                />
                <span v-if="row.student.typeName" class="leave-cell__main">
                  {{ row.student.typeName }}
                  <span v-if="row.student.days != null" class="leave-cell__days">{{ formatLeaveDays(row.student) }}</span>
                </span>
              </div>
              <span v-if="compactRange(row.student, narrow)" class="leave-cell__sub">{{ compactRange(row.student, narrow) }}</span>
            </div>
          </template>
        </el-table-column>

        <!-- 单号列：只有真的有申请的人才有；数字右对齐成一列整齐的参照系 -->
        <el-table-column v-if="!narrow" label="申请单号" width="200" align="right">
          <template #default="{ row }">
            <RequestNo v-if="row.student.requestNo" :value="row.student.requestNo" full />
            <span v-else class="org-stat__meta">—</span>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <!-- 个人视角：该生的请假记录（只有可下钻到个人的岗位才提供） -->
    <el-drawer v-model="studentDrawer" size="560px" :with-header="false" class="student-drawer">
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
            <el-table-column prop="typeName" label="假别" width="90" />
            <el-table-column label="时段" min-width="180">
              <template #default="{ row }">{{ formatLeaveRange(row) }}</template>
            </el-table-column>
            <el-table-column label="时长" width="80">
              <template #default="{ row }">{{ row.days != null ? row.days + ' 天' : '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="96">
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
 * 班级名册：学生平铺列表，顶部按学院 / 专业 / 班级筛选。
 *
 * <p>与考勤查询共用后端 /api/scope 系列接口，但页面结构独立：
 * 考勤查询看的是"本月台账"，这里看的是"当天谁在假、谁在等审批"。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { scopeTree, scopeStudents, scopeStudentLeaves } from '../api/scope'
import { nowInput } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'
import { formatDays as formatLeaveDays } from '../utils/leaveDays'
import EmptyState from './EmptyState.vue'
import MetricStrip from './MetricStrip.vue'
import RequestNo from './RequestNo.vue'
import StatusTag from './StatusTag.vue'

const props = defineProps({
  /** 统计日期（yyyy-MM-dd），由页面持有以便与其它筛选联动 */
  date: { type: String, default: '' },
  /** 口径说明的标签文案 */
  treeTitle: { type: String, default: '职责范围' },
  /** 兼容旧调用：无数据的兜底标题 */
  rosterTitle: { type: String, default: '学生明细' },
  /** 班级节点是否展示辅导员 */
  showCounselor: { type: Boolean, default: true }
})

const emit = defineEmits(['update:date', 'ready'])

const localDate = ref(props.date || nowInput().slice(0, 10))
const statusFilter = ref('ALL')
const keyword = ref('')
const students = ref([])
/** 专业级汇总（viewLevel=MAJOR 的岗位使用，例如学院分管领导）。 */
const majorRows = ref([])
const orgMeta = ref({ scopeLevel: 'COLLEGE', viewLevel: 'CLASS', colleges: [] })
const loading = ref(false)
const loadError = ref(false)

/** 学院分管领导等岗位的最大下钻粒度止于专业：只展示专业汇总，不展示学生个人请假明细。 */
const isMajorLevel = computed(() => orgMeta.value.viewLevel === 'MAJOR')

/**
 * 焦点：当前列表锁定在哪个组织节点上。
 *
 * <p>null = 全部范围；否则是学院 / 专业 / 班级节点，列表只显示该范围内的学生。
 */
const focus = ref(null)
/** 三个范围下拉的选中值（id），由它们共同决定焦点落在哪一级。 */
const selectedCollege = ref(null)
const selectedMajor = ref(null)
const selectedClass = ref(null)

const studentDrawer = ref(false)
const studentRow = ref(null)
const studentLeaves = ref([])
const studentLoading = ref(false)

/**
 * 表格可视高度。
 *
 * <p>指标条 + 工具栏把表格顶到了首屏中段，表格本身再长就要滚动才看得见底，
 * 这里按视口给一个上限，超出部分表格内部滚动；数据行少时不强制撑高，避免大片空白。
 */
const tableHeight = ref(520)

/** 窄屏：隐藏单号 / 班级列，让表格少一列、少一截横向滚动。 */
const narrow = ref(typeof window !== 'undefined' && window.innerWidth <= 760)

function syncTableHeight() {
  narrow.value = window.innerWidth <= 760
  tableHeight.value = narrow.value
    ? 420
    : Math.max(320, Math.min(720, window.innerHeight - 340))
}

/* ------------------------------------------------------------------ *
 * 状态与文案
 * ------------------------------------------------------------------ */

const statusLabel = (s) => ({ ON_LEAVE: '请假中', PENDING: '待审批', NONE: '在校' }[s] || '—')
const statusTone = (s) => ({ ON_LEAVE: 'warning', PENDING: 'danger', NONE: 'success' }[s] || 'neutral')

/** 时段去掉年份前缀：名册里同一天发生的事不需要反复看到 2026-。 */
function compactRange(row, short = false) {
  const raw = formatLeaveRange(row)
  if (!raw || raw === '—') return ''
  const text = raw.replace(/\d{4}-/g, '')
  // 窄屏放不下具体时刻，只留日期
  return short ? text.replace(/\s\d{2}:\d{2}/g, '') : text
}

/* ------------------------------------------------------------------ *
 * 数据：一次拉全量，客户端过滤
 * ------------------------------------------------------------------ */

const statusOptions = computed(() => [
  { label: '全部', value: 'ALL' },
  { label: '在假', value: 'ON_LEAVE' },
  { label: '待审', value: 'PENDING' }
])

/** 可下钻到个人层级的岗位（院长 / 党政联席会 / 管理员 / 考勤岗）才提供个人视角。 */
const canDrillStudent = computed(() => orgMeta.value.viewLevel === 'STUDENT')

const filtering = computed(() => statusFilter.value !== 'ALL' || keyword.value.trim() !== '')

const hit = (value, kw) => String(value || '').toLowerCase().includes(kw)

/** 客户端过滤：按状态 + 关键字在一次性取回的全量上本地筛选。 */
function applyFilter(list) {
  const kw = keyword.value.trim().toLowerCase()
  const st = statusFilter.value
  return list.filter((s) => {
    if (st === 'ON_LEAVE' && s.leaveStatus !== 'ON_LEAVE') return false
    if (st === 'PENDING' && s.leaveStatus !== 'PENDING') return false
    if (!kw) return true
    return hit(s.name, kw) || hit(s.studentNo, kw) || hit(s.className, kw)
      || hit(s.majorName, kw) || hit(s.collegeName, kw)
  })
}

const filteredStudents = computed(() => applyFilter(students.value))

/* ------------------------------------------------------------------ *
 * 焦点：树形选择器 + 面包屑
 * ------------------------------------------------------------------ */

/**
 * 组织结构：摊平成学院 / 专业 / 班级三级可选项。
 *
 * <p>直接用 /api/scope/tree 的结构（含人数），不用学生明细反推：
 * 三级的 id、名称、路径一次拿全，三个下拉之间按 id 联动，
 * 班级选项带上人数，下拉本身就是一张班级清单。
 */
const orgTree = computed(() => {
  const colleges = orgMeta.value.colleges || []
  return colleges.map((c) => {
    const cPath = [{ type: 'COLLEGE', orgId: c.collegeId, name: c.name }]
    const majors = (c.majors || []).map((m) => {
      const mPath = [...cPath, { type: 'MAJOR', orgId: m.majorId, name: m.name }]
      const classes = (m.classes || []).map((k) => ({
        value: 'k' + k.classId,
        label: `${k.name} · ${k.studentCount || 0} 人`,
        name: k.name,
        type: 'CLASS',
        orgId: k.classId,
        count: k.studentCount || 0,
        path: [...mPath, { type: 'CLASS', orgId: k.classId, name: k.name }]
      }))
      return {
        value: 'm' + m.majorId,
        label: m.name,
        name: m.name,
        type: 'MAJOR',
        orgId: m.majorId,
        path: mPath,
        classes
      }
    })
    return {
      value: 'c' + c.collegeId,
      label: c.name,
      name: c.name,
      type: 'COLLEGE',
      orgId: c.collegeId,
      path: cPath,
      majors
    }
  })
})

const collegeOptions = computed(() => orgTree.value)

/** 专业：选了学院就只列该学院的专业；没选就列全部，label 带学院前缀以区分重名。 */
const majorOptions = computed(() => {
  const cols = orgTree.value
  if (selectedCollege.value != null) {
    const col = cols.find(c => c.orgId === selectedCollege.value)
    return col ? col.majors : []
  }
  const out = []
  for (const col of cols) {
    for (const m of col.majors) {
      out.push({ ...m, label: `${col.name} / ${m.name}` })
    }
  }
  return out
})

/** 班级：选了专业只列该专业；否则列当前范围（学院内或全校）的全部班级。 */
const classOptions = computed(() => {
  const scoped = selectedMajor.value != null
  const out = []
  for (const m of majorOptions.value) {
    for (const k of m.classes) {
      out.push(scoped ? k : { ...k, label: `${m.name} / ${k.name} · ${k.count} 人` })
    }
  }
  return out
})

/** 专业级汇总按当前学院/专业筛选后再展示（学院领导只能看到专业粒度）。 */
const visibleMajorRows = computed(() => {
  if (!isMajorLevel.value) return majorRows.value
  const allowed = new Set(majorOptions.value.map((m) => m.orgId))
  return majorRows.value.filter((r) => allowed.has(r.majorId))
})

/** 三个下拉当前指向的节点：班级优先，其次专业，最后学院；都没选就是全部。 */
function currentFocusNode() {
  const cls = classOptions.value.find(k => k.orgId === selectedClass.value)
  if (cls) return cls
  const maj = majorOptions.value.find(m => m.orgId === selectedMajor.value)
  if (maj) return maj
  const col = collegeOptions.value.find(c => c.orgId === selectedCollege.value)
  return col || null
}

/** 下拉变化 → 重算焦点。学院变了，它下面的专业与班级就作废了。 */
function onCollegeChange() {
  selectedMajor.value = null
  selectedClass.value = null
  focus.value = currentFocusNode()
}

function onMajorChange() {
  selectedClass.value = null
  focus.value = currentFocusNode()
}

function onClassChange() {
  focus.value = currentFocusNode()
}

/** 面包屑 / 组织行 → 反向把三个下拉同步到该层级。 */
function syncSelections(node) {
  const path = (node && node.path) || []
  const col = path.find(p => p.type === 'COLLEGE')
  const maj = path.find(p => p.type === 'MAJOR')
  const cls = path.find(p => p.type === 'CLASS')
  selectedCollege.value = col ? col.orgId : null
  selectedMajor.value = maj ? maj.orgId : null
  selectedClass.value = cls ? cls.orgId : null
}

function focusNode(node) {
  if (!node) return
  syncSelections(node)
  focus.value = node
}

function focusRoot() {
  selectedCollege.value = null
  selectedMajor.value = null
  selectedClass.value = null
  focus.value = null
}

/**
 * 只有唯一选项时自动带上值。
 *
 * <p>职责范围里常常只有一个学院或专业（辅导员就带一个班），
 * 这种层级做成"可筛选的下拉"是假控件 —— 自动选上，
 * 真正需要选择的层级（班级）才留出选择空间。
 */
let autoSelected = false
async function autoSelectSingles() {
  if (autoSelected) return
  const cols = collegeOptions.value
  if (cols.length === 1) selectedCollege.value = cols[0].orgId
  await nextTick()
  const majors = majorOptions.value
  if (majors.length === 1) selectedMajor.value = majors[0].orgId
  await nextTick()
  const classes = classOptions.value
  if (classes.length === 1) selectedClass.value = classes[0].orgId
  autoSelected = true
}

/** 焦点范围内的学生（未过滤），用于指标条与口径。 */
const focusStudents = computed(() => {
  const f = focus.value
  if (!f) return students.value
  return students.value.filter((s) => {
    if (f.type === 'CLASS') return s.classId === f.orgId
    if (f.type === 'MAJOR') return s.majorId === f.orgId
    return s.collegeId === f.orgId
  })
})

const focusFiltered = computed(() => applyFilter(focusStudents.value))

const matchedCount = computed(() => (focus.value ? focusFiltered.value.length : filteredStudents.value.length))

/** 面包屑右侧的补充说明：当前范围有多大。 */
const scopeDetail = computed(() => {
  if (isMajorLevel.value) {
    const rows = visibleMajorRows.value
    const total = rows.reduce((n, r) => n + (r.studentCount || 0), 0)
    return `${rows.length} 个专业 · ${total} 名学生（专业级汇总）`
  }
  const f = focus.value
  if (!f) return ''
  const parts = [`${focusStudents.value.length} 名学生`]
  if (f.type === 'CLASS') {
    const cls = findClassMeta(f.orgId)
    if (cls) {
      if (cls.grade) parts.push(cls.grade + ' 级')
      if (cls.counselorName && props.showCounselor) parts.push('辅导员 ' + cls.counselorName)
    }
  }
  return parts.join(' · ')
})

function findClassMeta(classId) {
  for (const c of orgMeta.value.colleges || []) {
    for (const m of c.majors || []) {
      for (const k of m.classes || []) {
        if (k.classId === classId) return k
      }
    }
  }
  return null
}

/* ------------------------------------------------------------------ *
 * 组织树（组织浏览模式）
 * ------------------------------------------------------------------ */

/* ------------------------------------------------------------------ *
 * 表格行：学生平铺列表（不再按学院 / 专业 / 班级折叠成树）
 * ------------------------------------------------------------------ */

/** 平铺行：焦点范围内过滤后的学生，直接一行一人。 */
const visibleRows = computed(() =>
  focusFiltered.value.map((s) => ({
    rowId: 'd' + s.studentId,
    type: 'STUDENT',
    name: s.name,
    student: s
  }))
)

/* ------------------------------------------------------------------ *
 * 顶部指标：当前范围内的三个数字，这一页唯一的数字出口
 * ------------------------------------------------------------------ */

const metrics = computed(() => {
  if (isMajorLevel.value) {
    const sum = visibleMajorRows.value.reduce((acc, r) => {
      acc.total += r.studentCount || 0
      acc.onLeave += r.onLeave || 0
      acc.pending += r.pending || 0
      return acc
    }, { total: 0, onLeave: 0, pending: 0 })
    return [
      { key: 'total', label: '在册学生', value: sum.total, unit: '人', tone: 'neutral', hint: '当前范围内在册人数' },
      { key: 'onLeave', label: '当前在假', value: sum.onLeave, unit: '人', tone: 'warning', hint: '当日生效的请假' },
      { key: 'pending', label: '审批中学生', value: sum.pending, unit: '人', tone: 'danger', hint: '处于待审批状态的学生数（非本人待办）' }
    ]
  }
  const list = focus.value ? focusStudents.value : students.value
  const onLeave = list.filter((s) => s.leaveStatus === 'ON_LEAVE').length
  const pending = list.filter((s) => s.leaveStatus === 'PENDING').length
  return [
    { key: 'total', label: '在册学生', value: list.length, unit: '人', tone: 'neutral', hint: '当前范围内在册人数' },
    { key: 'onLeave', label: '当前在假', value: onLeave, unit: '人', tone: 'warning', hint: '当日生效的请假' },
    // 口径：这里数的是“范围内的学生”，不是“我的待办”；本人待办看审批中心。
    { key: 'pending', label: '审批中学生', value: pending, unit: '人', tone: 'danger', hint: '范围内处于待审批状态的学生数（非本人待办，本人任务见审批中心）' }
  ]
})

/** 口径说明：自己站在哪一层、能看到多大范围。 */
const scopeText = computed(() => {
  const colleges = orgMeta.value.colleges || []
  const classCount = colleges.reduce((n, c) => n + (c.classCount || 0), 0)
  const majorCount = colleges.reduce((n, c) => n + (c.majors?.length || 0), 0)
  const level = orgMeta.value.scopeLevel === 'ALL' ? '全校'
    : orgMeta.value.scopeLevel === 'COLLEGE' ? '学院级' : '班级级'
  if (classCount <= 1) return `${level}职责 · ${classCount} 个班级 · ${students.value.length} 名学生`
  return `${level}职责 · ${colleges.length} 个学院 · ${majorCount} 个专业 · ${classCount} 个班级`
})

const emptyTitle = computed(() => {
  if (statusFilter.value === 'ON_LEAVE') return '当前范围内没有在假学生'
  if (statusFilter.value === 'PENDING') return '当前范围内没有待审批申请'
  if (keyword.value.trim()) return `没有匹配「${keyword.value.trim()}」的学生`
  return '当前范围内没有学生'
})

/* ------------------------------------------------------------------ *
 * 交互
 * ------------------------------------------------------------------ */

function onDateChange(value) {
  if (!value) return
  emit('update:date', value)
  load()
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

/** 行左侧色条：在假 / 待审 一眼可辨，扫名册时不用逐格读标签。 */
function rowClass({ row }) {
  if (row.student.leaveStatus === 'ON_LEAVE') return 'row-on-leave'
  if (row.student.leaveStatus === 'PENDING') return 'row-pending'
  return ''
}

/* ------------------------------------------------------------------ *
 * 加载
 * ------------------------------------------------------------------ */

let seq = 0

async function load() {
  loading.value = true
  loadError.value = false
  const current = ++seq
  try {
    // 组织树与学生明细并行取：前者提供辅导员与口径，后者提供逐人状态
    const [treeRes, studentRes] = await Promise.all([
      scopeTree({ date: localDate.value }),
      scopeStudents({ date: localDate.value })
    ])
    if (current !== seq) return
    orgMeta.value = treeRes.data || { scopeLevel: 'COLLEGE', viewLevel: 'CLASS', colleges: [] }
    students.value = studentRes.data?.students || []
    majorRows.value = studentRes.data?.majors || []
    await autoSelectSingles()
    emit('ready', orgMeta.value)
  } catch (e) {
    if (current === seq) {
      loadError.value = true
      students.value = []
      majorRows.value = []
      orgMeta.value = { scopeLevel: 'COLLEGE', viewLevel: 'CLASS', colleges: [] }
    }
  } finally {
    if (current === seq) loading.value = false
  }
}

watch(() => props.date, (v) => {
  if (v && v !== localDate.value) {
    localDate.value = v
    load()
  }
})

onMounted(() => {
  syncTableHeight()
  window.addEventListener('resize', syncTableHeight)
  load()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncTableHeight)
})
</script>

<style scoped>
/* ---------- 整体 ---------- */
.roster {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.roster__panel { overflow: hidden; }

/* ---------- 工具栏 ---------- */
.roster__filterbar { row-gap: 10px; }
.roster__seg :deep(.el-segmented__item) { font-size: 14px; padding: 0 12px; }
/* 三个范围下拉并排一排 */
.roster__sel { flex: none; }
.roster__sel--college { width: 148px; }
.roster__sel--major { width: 148px; }
.roster__sel--class { width: 208px; }
.roster :deep(.el-select__wrapper) { font-size: 14px; }
.roster__search { width: 220px; }
.roster__hit { font-size: 13.5px; color: var(--ink-500); white-space: nowrap; }
.roster__hit b { color: var(--brand-600); font-weight: 650; font-variant-numeric: tabular-nums; }

/* 范围行：与主筛选分开，左右对齐，上下用细线分隔 */
.scope-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 10px 20px;
  border-bottom: 1px solid var(--line-light);
  background: var(--surface);
}

/* 下拉选项：左边名称、右边人数（下拉本身就是一张班级清单） */
:global(.roster-dropdown .el-select-dropdown__item) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}
:global(.roster-dropdown .opt-name) { font-size: 14px; }
:global(.roster-dropdown .opt-count) {
  font-size: 13px;
  color: var(--ink-400);
  font-variant-numeric: tabular-nums;
}

/* ---------- 位置条 ---------- */
.scope-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 10px 20px;
  border-bottom: 1px solid var(--line-light);
  background: var(--bg-subtle);
}
.scope-line__tag {
  font-size: 12.5px;
  font-weight: 650;
  color: var(--brand-700);
  background: var(--brand-50);
  border-radius: 6px;
  padding: 2px 8px;
  flex: none;
}
.scope-line__text { font-size: 13.5px; color: var(--ink-600); }
.scope-line__hint { font-size: 13px; color: var(--ink-400); margin-left: 4px; }
.scope-line__spacer { flex: 1 1 auto; }

/* 面包屑 */
.crumb {
  border: 0;
  background: transparent;
  padding: 0;
  font-size: 13.5px;
  color: var(--brand-600);
  cursor: pointer;
  border-radius: 4px;
}
.crumb:hover { color: var(--brand-700); text-decoration: underline; }
.crumb.is-current {
  color: var(--ink-800);
  font-weight: 650;
  cursor: default;
}
.crumb.is-current:hover { text-decoration: none; }
.crumb__sep { color: var(--ink-300); font-size: 13px; }

/* ---------- 层级列 ---------- */
.tree {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  padding-right: 12px;
}

.tree__name {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink-800);
  white-space: nowrap;
  flex: none;
}
.tree__name.is-STUDENT { font-weight: 600; }

.tree__no {
  font-size: 13px;
  color: var(--ink-400);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  flex: none;
}

/* 班级标签：平铺视图下归属班级成列展示 */
.tree__class {
  flex: none;
  font-size: 12.5px;
  color: var(--ink-600);
  background: var(--bg-subtle);
  border-radius: 5px;
  padding: 1px 7px;
  line-height: 1.5;
}

.tree__person { padding: 0; font-size: 13px; flex: none; }

/* ---------- 组织行计数（保留给空态 / 占位文案） ---------- */
.org-stat {
  display: flex;
  align-items: baseline;
  gap: 14px;
  flex-wrap: wrap;
}
/* 班级档案（年级 / 辅导员）：属于这一行的属性，推到列尾，人数统计因此左对齐成列 */
.org-stat__meta {
  font-size: 13px;
  color: var(--ink-400);
  white-space: nowrap;
  margin-left: auto;
  padding-left: 16px;
}
.org-stat__main { font-size: 14px; color: var(--ink-500); white-space: nowrap; }
.org-stat__main b { font-size: 15px; font-weight: 700; color: var(--ink-800); font-variant-numeric: tabular-nums; }
.org-stat__item { font-size: 13.5px; color: var(--ink-500); white-space: nowrap; }
.org-stat__item b { font-weight: 700; font-variant-numeric: tabular-nums; }
.org-stat__item.is-warning b { color: var(--warning); }
.org-stat__item.is-danger b { color: var(--danger); }

/* 表格行高收紧：减少少数据时的空荡感，同时一屏容纳更多学生行 */
.roster :deep(.el-table .el-table__cell) { padding: 10px 0; }
.roster :deep(.el-table th.el-table__cell) { height: 40px; }

/* ---------- 学生行的状态与请假 ---------- */
.leave-cell { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.leave-cell__head { display: flex; align-items: center; gap: 10px; min-width: 0; }
.leave-cell__main {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--ink-800);
  white-space: nowrap;
}
.leave-cell__days { margin-left: 8px; font-weight: 500; color: var(--ink-600); }
.leave-cell__sub { font-size: 13px; color: var(--ink-500); white-space: nowrap; }

/* ---------- 行状态色条 ---------- */
.roster :deep(.el-table__row.row-on-leave > td.el-table__cell:first-child) {
  box-shadow: inset 3px 0 0 var(--warning);
}
.roster :deep(.el-table__row.row-pending > td.el-table__cell:first-child) {
  box-shadow: inset 3px 0 0 var(--danger);
}

/* ---------- 个人抽屉 ---------- */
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
.head-name { font-size: 17px; font-weight: 650; color: var(--ink-900); }
.head-meta { font-size: 13px; color: var(--ink-500); margin-top: 2px; }
.head-close {
  width: 32px; height: 32px;
  border: 1px solid var(--line); border-radius: 8px; background: var(--surface);
  color: var(--ink-500); cursor: pointer; display: flex; align-items: center; justify-content: center; flex: none;
}
.head-close:hover { background: var(--bg-hover); color: var(--ink-900); }
.student-body { flex: 1; overflow-y: auto; padding: 16px 20px 24px; }

@media (max-width: 1024px) {
  .roster__search { width: 100%; }
  .roster__sel--college,
  .roster__sel--major { width: 130px; }
  .roster__sel--class { width: 160px; }
}
</style>
