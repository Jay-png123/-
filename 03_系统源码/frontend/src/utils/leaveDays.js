/**
 * 请假天数统一展示口径。
 * 只认落库的 `days`（后端 durationDays，单位：天，最小粒度 0.5 天）；
 * `periodSlot` 是旧单兼容字段，不再据此无条件显示 0.5 天。
 * 请假时长不混排小时：不满 24 小时已在后端折算为 0.5 天，前端一律按“天”展示。
 */

/**
 * 格式化请假天数。
 * @param {object|number|null} row 行数据（取 row.days），或直接传天数
 * @returns {string} 例如 "2 天"、"0.5 天"；缺失返回 "—"
 */
export function formatDays(row) {
  const days = typeof row === 'number' || typeof row === 'string' ? row : row?.days
  if (days == null || days === '') return '—'
  const n = Number(days)
  if (Number.isNaN(n)) return '—'
  // 去掉多余的尾零（2.0 → 2，0.5 保留；1.50 → 1.5）
  const text = Number.isInteger(n) ? String(n) : String(Number(n.toFixed(2)))
  return `${text} 天`
}
