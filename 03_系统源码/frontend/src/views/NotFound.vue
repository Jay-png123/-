<template>
  <div class="not-found page-enter">
    <div class="code">404</div>
    <h1 class="title">页面不存在或链接已失效</h1>
    <p class="desc">可能是地址有误，或该记录已被撤销、归档。</p>
    <div class="actions">
      <el-button @click="router.back()">返回上一页</el-button>
      <el-button type="primary" @click="router.push('/dashboard')">回到工作台</el-button>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
const router = useRouter()
</script>

<style scoped>
.not-found {
  min-height: 60vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
}
.code {
  font-size: 64px;
  font-weight: 700;
  letter-spacing: -.04em;
  color: var(--brand-200);
  line-height: 1;
  font-variant-numeric: tabular-nums;
}
.title { margin: 14px 0 0; font-size: 18px; font-weight: 650; color: var(--ink-900); }
.desc { margin: 6px 0 22px; font-size: 13px; color: var(--ink-500); }
.actions { display: flex; gap: 8px; }
</style>
