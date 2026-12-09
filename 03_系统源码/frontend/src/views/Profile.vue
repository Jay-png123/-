<template>
  <el-row :gutter="16">
    <el-col :span="10">
      <el-card>
        <template #header><b>个人信息</b></template>
        <el-descriptions :column="1" border>
          <el-descriptions-item label="姓名">{{ info.realName }}</el-descriptions-item>
          <el-descriptions-item label="账号">{{ info.username }}</el-descriptions-item>
          <el-descriptions-item v-if="info.studentNo" label="学号">{{ info.studentNo }}</el-descriptions-item>
          <el-descriptions-item label="角色">
            <el-tag v-for="(r, i) in info.roleNames" :key="i" size="small" style="margin-right:6px">{{ r }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item v-if="info.phone" label="联系电话">{{ info.phone }}</el-descriptions-item>
        </el-descriptions>
        <div class="actions">
          <el-button type="primary" @click="dialog = true">修改密码</el-button>
        </div>
      </el-card>
    </el-col>

    <el-col :span="14">
      <el-card>
        <template #header><b>我的范围</b></template>

        <template v-if="info.classes?.length">
          <div class="label">班级</div>
          <el-tag v-for="c in info.classes" :key="c.id" style="margin:0 6px 6px 0">{{ c.name }}</el-tag>
        </template>

        <template v-if="info.colleges?.length">
          <div class="label">学院</div>
          <el-tag v-for="c in info.colleges" :key="c.id" type="success" style="margin:0 6px 6px 0">{{ c.name }}</el-tag>
        </template>

        <template v-if="info.buildings?.length">
          <div class="label">负责楼栋</div>
          <el-tag v-for="b in info.buildings" :key="b" type="warning" style="margin:0 6px 6px 0">{{ b }}</el-tag>
        </template>

        <template v-if="info.courses?.length">
          <div class="label">承担课程</div>
          <el-table :data="info.courses" size="small" border>
            <el-table-column prop="name" label="课程" min-width="130" />
            <el-table-column label="上课时间" width="150">
              <template #default="{ row }">周{{ weekdays[row.weekday] }} 第{{ row.startPeriod }}-{{ row.endPeriod }}节</template>
            </el-table-column>
            <el-table-column prop="classroom" label="教室" width="110" />
            <el-table-column prop="className" label="班级" min-width="130" />
          </el-table>
        </template>

        <el-empty v-if="emptyScope" description="暂无数据范围，如需调整请联系管理员" :image-size="70" />
      </el-card>
    </el-col>
  </el-row>

  <el-dialog v-model="dialog" title="修改密码" width="420px">
    <el-form label-width="90px">
      <el-form-item label="原密码">
        <el-input v-model="form.oldPassword" type="password" show-password />
      </el-form-item>
      <el-form-item label="新密码">
        <el-input v-model="form.newPassword" type="password" show-password placeholder="至少 8 位" />
      </el-form-item>
      <el-form-item label="确认密码">
        <el-input v-model="form.confirm" type="password" show-password />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getProfile, changePassword } from '../api/profile'

const info = ref({})
const dialog = ref(false)
const saving = ref(false)
const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const weekdays = ['', '一', '二', '三', '四', '五', '六', '日']

const emptyScope = computed(() =>
  !info.value.classes?.length && !info.value.colleges?.length &&
  !info.value.buildings?.length && !info.value.courses?.length)

async function load() {
  const res = await getProfile()
  info.value = res.data || {}
}

async function submit() {
  if (form.newPassword !== form.confirm) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  saving.value = true
  try {
    await changePassword(form.oldPassword, form.newPassword)
    ElMessage.success('密码已修改')
    dialog.value = false
    form.oldPassword = ''
    form.newPassword = ''
    form.confirm = ''
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.actions { margin-top: 16px; }
.label { color: #606266; font-size: 13px; margin: 4px 0 8px; }
</style>
