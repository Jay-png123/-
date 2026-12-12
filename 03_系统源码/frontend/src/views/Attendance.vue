<template>
  <div class="page-enter">
    <PageHeader title="考勤查询" />

    <ScopeExplorer
      v-model:date="date"
      tree-title="考勤范围"
      roster-title="学生考勤明细"
      show-counselor
    />
  </div>
</template>

<script setup>
/**
 * 考勤查询：学院 / 专业 / 班级 / 学生个人 四级视角。
 *
 * <p>复用 ScopeExplorer：左侧按 学院 → 专业 → 班级 下钻，右侧是该范围的当天考勤明细；
 * 考勤岗属于组织级职能岗，可见范围按学院授权，因此能看到本学院全部班级而不是个别班。
 */
import { ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import ScopeExplorer from '../components/ScopeExplorer.vue'
import { nowInput } from '../utils/format'

const date = ref(nowInput().slice(0, 10))
</script>
