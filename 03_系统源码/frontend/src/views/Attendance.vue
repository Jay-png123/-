<template>
  <div class="page-enter">
    <PageHeader title="考勤查询" />
    <MonthLedger />
  </div>
</template>

<script setup>
/**
 * 考勤查询：月度请假台账。
 *
 * <p>这里原来是一个"某一天的在校名册"（日期选择 + 学生状态标签），但它回答不了考勤岗
 * 真正要回答的问题：这个学院/专业/班级/学生这个月请了多少假、有没有异常、能不能上报。
 * 现在改为以"月"为主维度的四级台账，导出与页面同口径。
 */
import PageHeader from '../components/PageHeader.vue'
import MonthLedger from '../components/MonthLedger.vue'
</script>
