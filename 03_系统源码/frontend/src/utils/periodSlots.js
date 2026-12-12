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

/** 补零 */
const pad = (n) => String(n).padStart(2, '0')

/** LocalDateTime（无时区）本地格式化为 YYYY-MM-DD HH:mm。 */
function fmtDT(value) {
  if (!value) return ''
  const raw = String(value).replace(' ', 'T')
  const d = new Date(raw)
  if (Number.isNaN(d.getTime())) return raw.slice(0, 16)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/**
 * 请假时间区间统一展示口径（P6）。
 * - 新单据：startTime ~ endTime，输出 YYYY-MM-DD HH:mm ~ YYYY-MM-DD HH:mm；
 * - 同日压缩为 YYYY-MM-DD HH:mm ~ HH:mm；
 * - 旧时段单据（periodSlot 非空、时刻缺失）按班次默认时刻补全，不再输出“上午/下午/晚上”文案。
 */
export function formatLeaveRange(row) {
  if (!row) return '—'
  let start = row.startTime
  let end = row.endTime
  if (row.periodSlot && PERIOD_SLOTS[row.periodSlot]) {
    const slot = PERIOD_SLOTS[row.periodSlot]
    const date = row.leaveDate || (start ? String(start).slice(0, 10) : '')
    if (!start && date) start = `${date}T${slot.time[0]}`
    if (!end && date) end = `${date}T${slot.time[1]}`
  }
  const s = fmtDT(start)
  if (!s) return '—'
  const e = fmtDT(end)
  if (!e) return s
  return s.slice(0, 10) === e.slice(0, 10) ? `${s} ~ ${e.slice(11)}` : `${s} ~ ${e}`
}
