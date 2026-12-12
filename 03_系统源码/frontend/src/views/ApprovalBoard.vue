<template>
  <div class="page-enter">
    <PageHeader
      title="审批中心"
    >
      <template #actions>
        <div class="segmented" role="tablist" aria-label="审批视图">
          <button
            type="button"
            role="tab"
            class="segmented__item"
            :class="{ 'is-active': active === 'todo' }"
            :aria-selected="active === 'todo'"
            @click="switchTab('todo')"
          >审批待办</button>
          <button
            type="button"
            role="tab"
            class="segmented__item"
            :class="{ 'is-active': active === 'handled' }"
            :aria-selected="active === 'handled'"
            @click="switchTab('handled')"
          >已办记录</button>
        </div>
        <el-button :loading="refreshing" @click="refresh">
          <el-icon><Refresh /></el-icon>刷新
        </el-button>
      </template>
    </PageHeader>

    <section class="panel board">
      <Transition name="view-fade" mode="out-in">
        <Pending v-if="active === 'todo'" ref="pendingRef" />
        <Handled v-else ref="handledRef" />
      </Transition>
    </section>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Pending from './Pending.vue'
import Handled from './Handled.vue'
import PageHeader from '../components/PageHeader.vue'

const route = useRoute()
const router = useRouter()
const pendingRef = ref(null)
const handledRef = ref(null)
const refreshing = ref(false)

/** 待办 / 已办在同一页面切换；当前视图与地址栏 query 同步，可直接分享/回退链接。 */
const active = ref(route.query.tab === 'handled' ? 'handled' : 'todo')

function switchTab(name) {
  if (active.value === name) return
  active.value = name
  router.replace({ query: name === 'handled' ? { tab: 'handled' } : {} })
}

/** 刷新当前视图的数据；子组件通过 defineExpose 暴露 reload。 */
async function refresh() {
  refreshing.value = true
  try {
    const target = active.value === 'handled' ? handledRef.value : pendingRef.value
    await target?.reload?.()
  } finally {
    refreshing.value = false
  }
}
</script>

<style scoped>
.board { overflow: hidden; }
</style>
