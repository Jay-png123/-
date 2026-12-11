<template>
  <!--
    统一页面壳：全站内容宽度只在这里定义，页面组件不要再写 max-width。
    - 默认：与全局令牌 --app-page-max 对齐（1600），大屏不再出现左右大片空白
    - fluid：统计、后台类宽表页面占满可用宽度
  -->
  <div class="page-shell" :class="{ 'is-fluid': fluid }">
    <slot />
  </div>
</template>

<script setup>
defineProps({
  /** true 时占满内容区宽度（宽表页面用） */
  fluid: { type: Boolean, default: false }
})
</script>

<style scoped>
.page-shell {
  width: 100%;
  max-width: var(--app-page-max);
  margin: 0 auto;
  min-height: calc(100vh - var(--app-header-h) - 40px);
}

.page-shell.is-fluid {
  max-width: none;
}

@media (max-width: 1100px) {
  .page-shell {
    max-width: 100%;
  }
}
</style>
