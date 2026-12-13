<template>
  <div v-if="steps.length" class="flow">
    <div v-for="(s, i) in steps" :key="s.id || i" class="flow-item" :class="stateOf(s)">
      <div class="rail">
        <div class="node">
          <el-icon v-if="s.action"><Check /></el-icon>
          <el-icon v-else-if="stateOf(s) === 'current'"><Loading /></el-icon>
          <span v-else class="hollow" />
        </div>
        <span v-if="i < steps.length - 1" class="line" />
      </div>

      <div class="body">
        <div class="row">
          <span class="role">{{ roleLabel(s.approverRoleCodeSnapshot) }}</span>
          <span class="state">{{ stateText(s) }}</span>
          <time v-if="s.actedAt" class="time">{{ fmtTime(s.actedAt) }}</time>
        </div>
        <div class="meta">第 {{ s.roundNo }} 轮 · 第 {{ s.stepNo }} 级</div>
        <div v-if="s.comment" class="comment">{{ s.comment }}</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { roleLabel, fmtTime } from '../utils/format'

const props = defineProps({
  steps: { type: Array, default: () => [] },
  currentRound: { type: [Number, String], default: 0 },
  /** 流程已结束（驳回/撤销/归档）时，未处理节点不再显示“待处理”。 */
  finished: { type: Boolean, default: false }
})

const ACTION_TEXT = {
  APPROVE: '已通过',
  REJECT: '已驳回',
  RETURN: '退回补充',
  /** 退回并指定节点后，重提轮次中沿用的层级：未重复审批，但不是"未开始"。 */
  AUTO_PASS: '沿用上一轮'
}

/** 本轮第一个未处理节点即“当前待办”。 */
const currentIndex = computed(() => {
  const round = Number(props.currentRound) || 0
  const list = props.steps.filter((s) => Number(s.roundNo) === round)
  const i = list.findIndex((s) => !s.action)
  return i >= 0 ? i + 1 : list.length
})

function stateOf(s) {
  if (s.action === 'REJECT') return 'rejected'
  if (s.action === 'RETURN') return 'returned'
  if (s.action) return 'done'
  if (props.finished) return 'waiting'
  const round = Number(props.currentRound) || 0
  if (Number(s.roundNo) === round && Number(s.stepNo) === currentIndex.value) return 'current'
  return 'waiting'
}

function stateText(s) {
  if (s.action) {
    const prev = Number(props.currentRound) && Number(s.roundNo) !== Number(props.currentRound)
    return prev ? `上轮 · ${ACTION_TEXT[s.action] || s.action}` : (ACTION_TEXT[s.action] || s.action)
  }
  if (props.finished) return '流程已结束'
  return stateOf(s) === 'current' ? '待处理' : '未开始'
}
</script>

<style scoped>
.flow { display: flex; flex-direction: column; }

.flow-item { display: flex; gap: 12px; }

.rail { display: flex; flex-direction: column; align-items: center; width: 24px; flex: none; }

.node {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  background: var(--info-soft);
  color: var(--ink-400);
  border: 1px solid transparent;
  flex: none;
}

.hollow { width: 7px; height: 7px; border-radius: 50%; background: #c7cfdd; }

.line { flex: 1; width: 1px; background: var(--line); margin: 4px 0; min-height: 26px; }

.body { flex: 1; min-width: 0; padding-bottom: 18px; }

.row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding-top: 1px; }
.role { font-size: 14px; font-weight: 600; color: var(--ink-800); }
.state { font-size: 12.5px; color: var(--ink-500); background: var(--bg-subtle); border-radius: 999px; padding: 1px 8px; }
.time { margin-left: auto; font-size: 12.5px; color: var(--ink-400); font-variant-numeric: tabular-nums; }
.meta { font-size: 12.5px; color: var(--ink-400); margin-top: 1px; }
.comment {
  margin-top: 6px;
  font-size: 13px;
  color: var(--ink-600);
  background: var(--bg-subtle);
  border-radius: 6px;
  padding: 7px 10px;
  line-height: 1.6;
}

/* 已完成 */
.flow-item.done .node { background: var(--success); color: #fff; }
.flow-item.done .line { background: #bfe8d7; }

/* 驳回 / 退回 */
.flow-item.rejected .node { background: var(--danger); color: #fff; }
.flow-item.returned .node { background: var(--violet); color: #fff; }
.flow-item.rejected .line,
.flow-item.returned .line { background: #e6eaf2; }

/* 当前待办：脉冲提示 */
.flow-item.current .node {
  background: var(--brand-600);
  color: #fff;
  box-shadow: 0 0 0 4px var(--brand-50);
}
.flow-item.current .role { color: var(--brand-600); }
.flow-item.current .state { background: var(--brand-50); color: var(--brand-600); font-weight: 600; }
.flow-item.current :deep(.el-icon) { animation: spin 1.8s linear infinite; }

@keyframes spin { to { transform: rotate(360deg); } }
</style>
