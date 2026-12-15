<template>
  <div class="page-enter">
    <PageHeader title="班级名册" :desc="desc" />

    <ScopeExplorer
      v-model:date="date"
      tree-title="职责范围"
      roster-title="学生明细"
      show-counselor
    />
  </div>
</template>

<script setup>
/**
 * 班级名册：学生平铺列表，按学院 / 专业 / 班级下拉筛选。
 *
 * <p>与考勤查询共用后端 /api/scope 系列接口，但页面结构独立：
 * 考勤查询看的是「本月台账」，这里看的是「当天谁在假、谁在等审批」。
 */
import { computed, ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import ScopeExplorer from '../components/ScopeExplorer.vue'
import { nowInput } from '../utils/format'
import { useUserStore } from '../store/user'

const date = ref(nowInput().slice(0, 10))

const store = useUserStore()

// 学院分管领导在本系统里只到专业层：页面写明"不展示个人明细"，
// 避免标题写"筛选学生"却只出专业汇总，让人误以为还能按人查。
const desc = computed(() => (store.role === 'COLLEGE_LEADER'
  ? '按学院 / 专业查看在册、在假与待审批汇总；本岗位不展示学生个人请假明细。'
  : '按学院 / 专业 / 班级筛选学生，查看当天在假与待审批情况。'))
</script>
