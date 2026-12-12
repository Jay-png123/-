<template>
  <div class="empty">
    <div class="empty__icon"><el-icon><component :is="icon" /></el-icon></div>
    <div class="empty__title">{{ title }}</div>
    <p v-if="desc" class="empty__desc">{{ desc }}</p>
    <slot />
  </div>
</template>

<script setup>
defineProps({
  title: { type: String, default: '暂无数据' },
  desc: { type: String, default: '' },
  icon: { type: String, default: 'Files' }
})
</script>
