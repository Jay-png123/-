<template>
  <el-card>
    <div class="bar">
      <div class="filters">
        <el-radio-group v-model="mode" @change="load">
          <el-radio-button value="rooms">全量名单</el-radio-button>
          <el-radio-button value="spot">随机抽查</el-radio-button>
        </el-radio-group>
        <el-input-number v-if="mode === 'spot'" v-model.number="spotSize" :min="1" :max="20"
                         size="small" style="width: 110px" @change="load" />
      </div>
      <div>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:170px; margin-right:8px" @change="load" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <el-alert v-if="!loading && !buildings.length" type="warning" :closable="false"
              title="当前账号没有配置楼栋范围，请联系管理员在「账号与授权」中设置" />

    <el-row :gutter="16" v-if="mode === 'rooms' && buildings.length">
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ rooms.length }}</div><div class="hint">负责房间数</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ onLeaveCount }}</div><div class="hint">当天请假人数</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ occupants }}</div><div class="hint">在册住宿人数</div></el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" v-if="mode === 'spot'">
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ spotTotal }}</div><div class="hint">在册住宿</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ spotSampleSize }}</div><div class="hint">本次抽查</div></el-card>
      </el-col>
      <el-col :span="8">
        <el-card shadow="never"><div class="num">{{ spotOnLeave }}</div><div class="hint">抽查中请假</div></el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" v-if="mode === 'rooms'" style="margin-top:12px">
      <el-col :span="12" v-for="room in rooms" :key="room.roomId">
        <el-card shadow="never" class="room-card">
          <div class="room-head">
            <span class="room-name">{{ room.building }} {{ room.roomNo }}</span>
            <el-tag size="small" :type="room.onLeaveCount > 0 ? 'warning' : 'success'">
              {{ room.onLeaveCount > 0 ? room.onLeaveCount + ' 人请假' : '全员在寝' }}
            </el-tag>
          </div>
          <el-table :data="room.occupants" size="small" border>
            <el-table-column prop="studentName" label="姓名" width="90" />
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

    <el-row v-if="mode === 'spot'" style="margin-top:12px">
      <el-col :span="24">
        <el-card shadow="never">
          <el-alert type="info" :closable="false" class="spot-tip"
                    title="随机抽查：每次加载从在册住宿学生中随机抽取，用于模拟学生会夜间不定点查寝。" />
          <el-table :data="spotStudents" size="small" border style="margin-top:12px">
            <el-table-column prop="studentName" label="姓名" width="110" />
            <el-table-column prop="studentNo" label="学号" width="140" />
            <el-table-column prop="className" label="班级" width="160" show-overflow-tooltip />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="row.onLeave ? 'warning' : 'success'">
                  {{ row.onLeave ? '请假' : '在寝' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="假别 / 时间" min-width="220">
              <template #default="{ row }">
                <span v-if="row.onLeave">{{ row.typeName }}｜{{ slotText(row) }}</span>
                <span v-else class="hint">—</span>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-empty v-if="!loading && error" description="加载失败，请点击重试" :image-size="70">
      <el-button type="primary" plain @click="load">重新加载</el-button>
    </el-empty>
  </el-card>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { getDormRooms, getDormSpotCheck } from '../api/duty'
import { fmtMinute, nowInput } from '../utils/format'
import { PERIOD_SLOTS } from '../utils/periodSlots'

const loading = ref(false)
const error = ref(false)
const date = ref(nowInput().slice(0, 10))
const mode = ref('rooms')
const rooms = ref([])
const buildings = ref([])
const onLeaveCount = ref(0)

// 随机抽查模式数据
const spotStudents = ref([])
const spotTotal = ref(0)
const spotSampleSize = ref(0)
const spotSize = ref(5)
const spotOnLeave = computed(() => spotStudents.value.filter((s) => s.onLeave).length)

// 竞态防护：仅最后一次请求的结果可写入，旧请求返回后直接丢弃，避免日期与数据错配。
let loadSeq = 0

function slotText(row) {
  const slot = PERIOD_SLOTS[row.periodSlot]
  const date = row.leaveDate || row.startTime?.slice(0, 10) || '—'
  return slot ? `${date} ${slot.label}（${slot.range}）` : `${fmtMinute(row.startTime)} ~ ${fmtMinute(row.endTime)}`
}

const occupants = computed(() => rooms.value.reduce((n, r) => n + (r.occupants?.length || 0), 0))

async function load() {
  loading.value = true
  error.value = false
  const seq = ++loadSeq
  try {
    if (mode.value === 'spot') {
      const res = await getDormSpotCheck(date.value, spotSize.value)
      if (seq !== loadSeq) return
      spotStudents.value = res.data?.students || []
      spotTotal.value = res.data?.total || 0
      spotSampleSize.value = res.data?.sampleSize || 0
    } else {
      const res = await getDormRooms(date.value)
      if (seq !== loadSeq) return
      rooms.value = res.data?.rooms || []
      buildings.value = res.data?.buildings || []
      onLeaveCount.value = res.data?.onLeaveCount || 0
    }
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: flex-end; align-items: center; margin-bottom: 16px; }
.hint { color: #6b7789; font-size: 12px; }
.room-card { margin-top: 12px; }
.room-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.room-name { font-size: 16px; font-weight: 600; }
.num { font-size: 26px; font-weight: 600; color: var(--app-primary); }
.spot-tip { margin-bottom: 12px; }
</style>
