<template>
  <div class="state-panel">
    <el-skeleton v-if="loading" :rows="4" animated />
    <el-result v-else-if="error" icon="error" title="加载失败" :sub-title="errorText">
      <template #extra>
        <el-button type="primary" plain @click="onRetry">重新加载</el-button>
      </template>
    </el-result>
    <el-empty v-else-if="!items.length" :description="emptyText" :image-size="70" />
  </div>
</template>

<script setup>
defineProps({
  loading: { type: Boolean, default: false },
  error: { type: Boolean, default: false },
  items: { type: Array, default: () => [] },
  emptyText: { type: String, default: '暂无数据' },
  errorText: { type: String, default: '网络或服务异常，请稍后重试' }
})
const emit = defineEmits(['retry'])
function onRetry() {
  emit('retry')
}
</script>

<style scoped>
.state-panel { padding: 24px 0; }
</style>
