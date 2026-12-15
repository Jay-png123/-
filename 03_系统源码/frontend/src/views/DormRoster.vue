<template>
  <div class="page-enter">
    <PageHeader title="查寝名单" />

    <div class="stack">
      <!--
        四级定位改为级联：区域 → 楼栋 → 楼层 → 房间。
        每一级只列出上一级范围内的选项，避免出现"选了 A 区却能筛到 B 区"的无效组合。
      -->
      <div class="filterbar filterbar--plain dorm-filters">
        <el-select v-model="area" placeholder="全部区域" clearable style="width:120px" @change="onAreaChange">
          <el-option v-for="a in areas" :key="a" :label="a" :value="a" />
        </el-select>
        <el-select v-model="building" placeholder="全部楼栋" clearable style="width:130px"
                   :disabled="!area" @change="onBuildingChange">
          <el-option v-for="b in buildings" :key="b" :label="b" :value="b" />
        </el-select>
        <el-select v-model="floorNo" placeholder="全部楼层" clearable style="width:110px"
                   :disabled="!building" @change="onFloorChange">
          <el-option v-for="f in floors" :key="f" :label="f + ' 层'" :value="f" />
        </el-select>
        <el-select v-model="roomNo" placeholder="全部房间" clearable filterable style="width:120px"
                   :disabled="!floorNo" @change="reload">
          <el-option v-for="r in rooms" :key="r" :label="r" :value="r" />
        </el-select>
        <el-input v-model="keyword" placeholder="姓名 / 学号" clearable style="width:150px" @change="reload">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:150px" @change="reload" />
        <el-button @click="resetFilters"><el-icon><RefreshLeft /></el-icon>重置</el-button>
        <div class="filterbar__spacer" />
        <span class="filterbar__count"><b>{{ displayRooms.length }}</b> 个房间</span>
      </div>

      <MetricStrip :items="metrics" :columns="3" />

      <section class="panel">
        <header class="panel__head">
          <div>
            <div class="panel__title">房间名册</div>
            <div class="panel__desc">
              状态口径：按所选日期判断，无有效请假记录显示为「在寝」；本页不记录查寝点名时点，需现场核实
            </div>
          </div>
        </header>

        <div v-loading="loading" class="rooms">
          <EmptyState v-if="!loading && error" icon="WarningFilled" title="加载失败" desc="网络或服务异常，请点击重试">
            <el-button type="primary" plain @click="reload">重新加载</el-button>
          </EmptyState>
          <EmptyState
            v-else-if="!loading && !displayRooms.length && keyword"
            icon="Search"
            title="没有匹配的住宿学生"
            desc="当前房间范围内没有姓名或学号匹配的学生，可清空关键字或放宽房间筛选。"
          >
            <el-button plain @click="keyword = ''; reload()">清空关键字</el-button>
          </EmptyState>
          <EmptyState
            v-else-if="!loading && !displayRooms.length"
            icon="House"
            title="当前条件下无房间或住宿学生"
            desc="试着放宽区域、楼栋、楼层或房间筛选。"
          />

          <article v-for="room in displayRooms" :key="room.roomId" class="room">
            <header class="room__head">
              <div class="room__name">
                <span class="room__no">{{ room.building }} {{ room.roomNo }}</span>
                <span class="room__loc">{{ room.area }} · {{ room.floorNo }} 层</span>
              </div>
              <span class="room__status" :class="room.onLeaveCount > 0 ? 'is-warning' : 'is-success'">
                {{ room.onLeaveCount > 0 ? room.onLeaveCount + ' 人请假' : '本室无请假记录' }}
              </span>
            </header>

            <div class="rows">
              <div
                v-for="o in room.occupants"
                :key="o.studentNo"
                class="row-item occupant"
                :class="o.onLeave ? 'is-warning' : ''"
              >
                <div class="row-item__main">
                  <div class="row-item__title">
                    {{ o.studentName }}
                    <span class="occ-no">{{ o.studentNo }}</span>
                  </div>
                  <div class="row-item__meta">
                    <span>{{ o.className }}</span>
                    <template v-if="o.onLeave">
                      <span class="sep">·</span>
                      <span>{{ o.typeName }}</span>
                      <span class="sep">·</span>
                      <span>{{ slotText(o) }}</span>
                    </template>
                  </div>
                </div>
                <!-- 查寝看的是“人在不在寝”：无请假记录按在寝显示，但注明是推算口径 -->
                <span class="occ-status" :class="o.onLeave ? 'is-warning' : 'is-success'">
                  {{ o.onLeave ? '请假' : '在寝' }}
                </span>
              </div>
            </div>
          </article>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import MetricStrip from '../components/MetricStrip.vue'
import EmptyState from '../components/EmptyState.vue'
import { getDormRooms, getDormFilters } from '../api/duty'
import { nowInput } from '../utils/format'
import { formatLeaveRange } from '../utils/periodSlots'

const loading = ref(false)
const error = ref(false)
const date = ref(nowInput().slice(0, 10))
const area = ref('')
const building = ref('')
const floorNo = ref(null)
const roomNo = ref('')
const keyword = ref('')
/** 后端返回的级联树：区域 → 楼栋 → 楼层 → 房间。 */
const tree = ref([])
const roomItems = ref([])
const onLeaveCount = ref(0)

// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

function slotText(row) { return formatLeaveRange(row) }

const areas = computed(() => tree.value.map((a) => a.area))

/** 当前区域下的楼栋。 */
const buildings = computed(() => {
  const node = tree.value.find((a) => a.area === area.value)
  return node ? node.buildings.map((b) => b.building) : []
})

/** 当前楼栋下的楼层。 */
const floors = computed(() => {
  const node = tree.value.find((a) => a.area === area.value)
  const b = node?.buildings.find((x) => x.building === building.value)
  return b ? b.floors.map((f) => f.floorNo) : []
})

/** 当前楼层下的房间号。 */
const rooms = computed(() => {
  const node = tree.value.find((a) => a.area === area.value)
  const b = node?.buildings.find((x) => x.building === building.value)
  const f = b?.floors.find((x) => x.floorNo === floorNo.value)
  return f ? f.rooms : []
})

const occupants = computed(() => roomItems.value.reduce((n, r) => n + (r.occupants?.length || 0), 0))

/**
 * 展示用房间列表：丢掉没有住宿学生的空房间。
 * 之前按房号 + 关键字筛选无匹配时，101 仍会以“无请假记录 / 0 人”的空房间留在页面上，
 * 看起来像“这间房没人请假”，实际是“没有任何符合条件的住宿学生”。
 */
const displayRooms = computed(() => roomItems.value.filter((r) => (r.occupants?.length || 0) > 0))

const metrics = computed(() => [
  { key: 'rooms', label: '房间数', value: displayRooms.value.length, tone: 'brand' },
  { key: 'onLeave', label: '当天请假', value: onLeaveCount.value, unit: '人', tone: 'warning' },
  { key: 'occupants', label: '在册住宿', value: occupants.value, unit: '人', tone: 'success' }
])

async function loadFilters() {
  try {
    const res = await getDormFilters()
    tree.value = res.data?.areas || []
  } catch (e) {
    // 筛选项失败不阻断名单
  }
}

async function load() {
  loading.value = true
  error.value = false
  const seq = ++loadSeq
  try {
    const res = await getDormRooms({
      date: date.value,
      area: area.value || undefined,
      building: building.value || undefined,
      floorNo: floorNo.value ?? undefined,
      roomNo: roomNo.value || undefined,
      keyword: keyword.value || undefined
    })
    if (seq !== loadSeq) return
    roomItems.value = res.data?.rooms || []
    onLeaveCount.value = res.data?.onLeaveCount || 0
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

/** 级联：换区域要清掉下级选择，否则会出现"区域 A + 楼栋 B"的错配组合。 */
function onAreaChange() {
  building.value = ''
  floorNo.value = null
  roomNo.value = ''
  reload()
}

function onBuildingChange() {
  floorNo.value = null
  roomNo.value = ''
  reload()
}

function onFloorChange() {
  roomNo.value = ''
  reload()
}

/** 清空定位与关键字、回到今天，重新拉取房间名册。 */
function resetFilters() {
  date.value = nowInput().slice(0, 10)
  area.value = ''
  building.value = ''
  floorNo.value = null
  roomNo.value = ''
  keyword.value = ''
  reload()
}

function reload() {
  load()
}

onMounted(() => {
  loadFilters()
  load()
})
</script>

<style scoped>
.dorm-filters { margin-bottom: 4px; }
.sep { color: var(--ink-300); }

.rooms { display: flex; flex-direction: column; }

/* 房间：一个分组标题 + 若干行，不再每间房套一张卡片 */
.room { border-top: 1px solid var(--line); }
.room:first-child { border-top: none; }

.room__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 20px;
  background: var(--bg-subtle);
}
.room__name { display: flex; align-items: baseline; gap: 8px; min-width: 0; }
.room__no { font-size: 13.5px; font-weight: 650; color: var(--ink-900); }
.room__loc { font-size: 13px; color: var(--ink-500); }
.room__status {
  font-size: 13px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  flex: none;
}
.room__status.is-warning { background: var(--warning-soft); color: var(--warning); }
.room__status.is-success { background: var(--success-soft); color: var(--success); }

.occupant { padding: 11px 20px; }
.occ-no { font-size: 12.5px; font-weight: 400; color: var(--ink-400); font-family: var(--font-num); }
.occ-status { font-size: 13px; font-weight: 600; flex: none; }
.occ-status.is-warning { color: var(--warning); }
.occ-status.is-success { color: var(--success); }

@media (max-width: 900px) {
  .dorm-filters :deep(.el-select),
  .dorm-filters :deep(.el-input),
  .dorm-filters :deep(.el-date-editor) { width: 100% !important; }
}
</style>
