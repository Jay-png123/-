<template>
  <el-card>
    <div class="bar">
      <h3>我的课程与请假学生</h3>
      <div>
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD"
                        placeholder="选择日期" style="width:170px; margin-right:8px" @change="load" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>
    <p class="hint">
      仅显示你本人承担的课程；「今天是否上课」按周次与单双周判断，请假名单只统计与该课程
      上课节次时间真正重叠的已批准申请（第 {{ week }} 教学周）。
    </p>

    <el-empty v-if="!loading && !courses.length" description="你还没有配置课程，请联系管理员" />

    <el-card v-for="c in courses" :key="c.courseId" shadow="never" class="course-card">
      <div class="course-head">
        <div>
          <span class="course-name">{{ c.name }}</span>
          <el-tag size="small" type="info" style="margin-left:8px">{{ c.code }}</el-tag>
          <el-tag size="small" :type="c.meetsToday ? 'success' : 'info'" style="margin-left:8px">
            {{ c.meetsToday ? '今天有课' : '今天无课' }}
          </el-tag>
        </div>
        <div class="hint">
          {{ c.className }} · 周{{ weekdayLabel(c.weekday) }} 第 {{ c.startPeriod }}-{{ c.endPeriod }} 节
          （{{ c.periods }} 节）<span v-if="c.classroom"> · {{ c.classroom }}</span>
          <span v-if="c.weeks"> · {{ c.weeks }}</span>
          · 选课 {{ c.studentCount }} 人 · 请假 {{ c.leavingStudents.length }} 人
        </div>
      </div>
      <el-table :data="c.leavingStudents" size="small" border>
        <el-table-column prop="studentName" label="学生" width="110" />
        <el-table-column prop="studentNo" label="学号" width="130" />
        <el-table-column prop="typeName" label="假别" width="90" />
        <el-table-column label="请假时间" min-width="260">
          <template #default="{ row }">{{ fmtTime(row.startTime) }} ~ {{ fmtTime(row.endTime) }}</template>
        </el-table-column>
        <el-table-column prop="days" label="天数" width="80" />
        <el-table-column prop="requestNo" label="单号" min-width="180" show-overflow-tooltip />
      </el-table>
      <el-empty v-if="!c.leavingStudents.length" description="本课程当天无人请假" :image-size="60" />
    </el-card>
  </el-card>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { getTeacherSchedule } from '../api/duty'
import { fmtTime } from '../utils/format'

const loading = ref(false)
const date = ref(new Date().toISOString().slice(0, 10))
const courses = ref([])
const week = ref(0)

const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']
const weekdayLabel = (n) => weekdays[n] || n

async function load() {
  loading.value = true
  try {
    const res = await getTeacherSchedule(date.value)
    courses.value = res.data?.courses || []
    week.value = res.data?.week || 0
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.hint { color: #909399; font-size: 12px; }
.course-card { margin-top: 12px; }
.course-head { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 8px; flex-wrap: wrap; gap: 8px; }
.course-name { font-size: 16px; font-weight: 600; }
</style>
