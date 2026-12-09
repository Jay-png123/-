/**
 * 展示层格式化工具。
 * 后端返回 LocalDateTime 序列化为 ISO 字符串（2026-12-08T16:00:00），
 * 页面上直接显示会带一个 T，这里统一转换成人类可读格式。
 */

export function fmtTime(value) {
  if (!value) return '—'
  let s = String(value)
  s = s.replace('T', ' ')
  s = s.replace(/\.\d+$/, '')       // 去掉毫秒
  if (s.length > 19) s = s.slice(0, 19)
  return s
}

/** 只保留到分钟，用于列表里省空间 */
export function fmtMinute(value) {
  const s = fmtTime(value)
  return s === '—' ? s : s.slice(0, 16)
}

export const ROLE_LABELS = {
  STUDENT: '学生',
  COUNSELOR: '辅导员',
  COLLEGE_LEADER: '学院分管领导',
  DEAN: '院长',
  PARTY_COMMITTEE: '党政联席会',
  ADMIN: '管理员',
  TEACHER: '任课教师',
  DORM: '查寝人员'
}

export function roleLabel(code) {
  if (!code) return '—'
  return ROLE_LABELS[code] || code
}
