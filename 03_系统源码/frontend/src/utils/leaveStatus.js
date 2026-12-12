/**
 * 请假状态文案与标签配色的唯一来源。
 *
 * 之前 Pending / Handled / MyRequests 各自抄了一份 statusMap，文案已经开始漂移
 * （"转休学" 与 "转休学办理"），新增状态时必然漏改其中一处。
 * 这里按 leave_request.status 的取值集中维护，页面只引用 requestStatusLabel。
 */
/**
 * 状态元数据两处口径分开但同源：
 * - tone：StatusTag 自定义胶囊语义（brand/success/warning/danger/violet/neutral）；
 * - color：图表（环图/柱图）直接使用的十六进制语义色，避免按调色板顺序取色导致语义错位。
 */
export const REQUEST_STATUS = {
  PENDING:   { label: '审批中',   tone: 'warning', color: '#b54708' },
  APPROVED:  { label: '已批准',   tone: 'success', color: '#067647' },
  REJECTED:  { label: '已驳回',   tone: 'danger',  color: '#b42318' },
  RETURNED:  { label: '退回补充', tone: 'violet',  color: '#5b3fd6' },
  REVOKED:   { label: '已撤销',   tone: 'neutral', color: '#5b6b82' },
  ON_LEAVE:  { label: '休假中',   tone: 'brand',   color: '#3b62ea' },
  // 同语义色在图表里分深浅，避免环图出现两块同色扇区。
  REFERRED:  { label: '转休学办理', tone: 'violet', color: '#8b6dff' },
  COMPLETED: { label: '已销假',   tone: 'success', color: '#38b48a' },
  ARCHIVED:  { label: '已归档',   tone: 'neutral', color: '#94a3b8' }
}

export const requestStatusLabel = (status) => REQUEST_STATUS[status]?.label || status || '—'

export const requestStatusTone = (status) => REQUEST_STATUS[status]?.tone || 'neutral'

/** 图表语义色：状态分布环图按状态取色，与 StatusTag 胶囊保持一致。 */
export const requestStatusColor = (status) => REQUEST_STATUS[status]?.color || '#5b6b82'

/** 销假记录（return_record）状态，与申请状态是两套取值，不要混用。 */
export const CHECK_IN_STATUS = {
  WAITING_COUNSELOR: { label: '待核验', type: 'warning' },
  FOLLOW_UP: { label: '跟进中', type: 'info' },
  COMPLETED: { label: '已销假', type: 'success' }
}

export const checkInStatusLabel = (status) => CHECK_IN_STATUS[status]?.label || status || '—'

export const checkInStatusType = (status) => CHECK_IN_STATUS[status]?.type || 'info'
