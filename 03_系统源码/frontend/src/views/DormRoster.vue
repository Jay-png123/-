<template>
  <el-card>
    <div class="bar">
      <div class="filters">
        <el-select v-model="area" placeholder="全部区域" clearable style="width:120px" @change="reload">
          <el-option v-for="a in filterData.areas" :key="a" :label="a" :value="a" />
        </el-select>
        <el-select v-model="building" placeholder="全部楼栋" clearable style="width:130px" @change="reload">
          <el-option v-for="b in filterData.buildings" :key="b" :label="b" :value="b" />
        </el-select>
        <el-select v-model="floorNo" placeholder="全部楼层" clearable style="width:110px" @change="reload">
          <el-option v-for="f in filterData.floors" :key="f" :label="f + ' 层'" :value="f" />
        </el-select>
        <el-input v-model="keyword" placeholder="姓名 / 学号" clearable style="width:160px" @change="reload" />
      </div>
      <div>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:170px; margin-right:8px" @change="reload" />
        <el-button :loading="loading" @click="reload">刷新</el-button>
      </div>
    </div>

    <el-row :gutter="16">
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ rooms.length }}</div><div class="hint">房间数</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ onLeaveCount }}</div><div class="hint">当天请假人数</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ occupants }}</div><div class="hint">在册住宿人数</div></el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" style="margin-top:12px">
      <el-col :span="12" v-for="room in rooms" :key="room.roomId">
        <el-card shadow="never" class="room-card">
          <div class="room-head">
            <span class="room-name">{{ room.area }} · {{ room.building }} {{ room.floorNo }}层 {{ room.roomNo }}</span>
            <el-tag size="small" :type="room.onLeaveCount > 0 ? 'warning' : 'success'">
              {{ room.onLeaveCount > 0 ? room.onLeaveCount + ' 人请假' : '全员在寝' }}
            </el-tag>
          </div>
          <el-table :data="room.occupants" size="small" border>
            <el-table-column prop="studentName" label="姓名" width="90" />
            <el-table-column prop="studentNo" label="学号" width="120" />
            <el-table-column prop="className" label="班级" width="140" show-overflow-tooltip />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.onLeave ? 'warning' : 'success'">
                  {{ row.onLeave ? '请假' : '在寝' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="假别 / 时间" min-width="200">
              <template #default="{ row }">
                <span v-if="row.onLeave">{{ row.typeName }}｜{{ slotText(row) }}</span>
                <span v-else class="hint">—</span>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-empty v-if="!loading && !rooms.length" description="当前条件下无房间或住宿学生" :image-size="70" />
    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
      <el-button type="primary" plain @click="reload">重新加载</el-button>
    </el-empty>
  </el-card>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { getDormRooms, getDormFilters } from '../api/duty'
import { fmtMinute, nowInput } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const loading = ref(false)
const error = ref(false)
const date = ref(nowInput().slice(0, 10))
const area = ref('')
const building = ref('')
const floorNo = ref(null)
const keyword = ref('')
const filterData = ref({ areas: [], buildings: [], floors: [] })
const rooms = ref([])
const onLeaveCount = ref(0)

// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const d = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${d} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

const occupants = computed(() => rooms.value.reduce((n, r) => n + (r.occupants?.length || 0), 0))

async function loadFilters() {
  try {
    const res = await getDormFilters()
    filterData.value = res.data || { areas: [], buildings: [], floors: [] }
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
      keyword: keyword.value || undefined
    })
    if (seq !== loadSeq) return
    rooms.value = res.data?.rooms || []
    onLeaveCount.value = res.data?.onLeaveCount || 0
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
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
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; gap: 12px; flex-wrap: wrap; }
.filters { display: flex; gap: 8px; flex-wrap: wrap; }
.hint { color: #6b7789; font-size: 12px; }
.room-card { margin-top: 12px; }
.room-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.room-name { font-size: 15px; font-weight: 600; }
.num { font-size: 26px; font-weight: 600; color: var(--app-primary); }
</style>
