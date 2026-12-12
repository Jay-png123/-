<template>
  <div class="page-enter">
    <PageHeader title="班级名册" />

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
 * 班级名册：按 学院 → 专业 → 班级 下钻，右侧展示该范围内的学生履职状态。
 *
 * <p>与考勤查询共用 ScopeExplorer 组件与后端 /api/scope 系列接口，
 * 两个页面的可见范围与计数口径不会出现分叉。
 */
import { ref } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import ScopeExplorer from '../components/ScopeExplorer.vue'
import { nowInput } from '../utils/format'

const date = ref(nowInput().slice(0, 10))
</script>

<style scoped>
/* 名册列宽在本页统一，避免同一份数据在两个页面呈现不同的列宽 */
:deep(.el-table .cell) { line-height: 1.6; }
</style>
