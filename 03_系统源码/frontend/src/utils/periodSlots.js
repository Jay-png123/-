/**
 * 请假班次（时段）公共定义。
 * 全前端统一引用，避免作息时间在多个页面各自硬编码、后续口径漂移。
 */
export const PERIOD_SLOTS = {
  MORNING: { label: '上午', range: '08:20–12:00', time: ['08:20:00', '12:00:00'] },
  AFTERNOON: { label: '下午', range: '14:30–18:10', time: ['14:30:00', '18:10:00'] },
  EVENING: { label: '晚上', range: '19:00–21:35', time: ['19:00:00', '21:35:00'] }
}

/** 全天默认起止时刻，与作息节次表对齐。 */
export const ALL_DAY_TIME = ['08:20:00', '18:10:00']

export function slotText(slot) {
  const s = PERIOD_SLOTS[slot]
  return s ? `${s.label}（${s.range}）` : ''
}
