/**
 * 请假状态文案与标签配色的唯一来源。
 *
 * 之前 Pending / Handled / MyRequests 各自抄了一份 statusMap，文案已经开始漂移
 * （"转休学" 与 "转休学办理"），新增状态时必然漏改其中一处。
 * 这里按 leave_request.status 的取值集中维护，页面只引用 requestStatusLabel/Type。
 */
export const REQUEST_STATUS = {
  PENDING: { label: '审批中', type: 'warning' },
  APPROVED: { label: '已批准', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  RETURNED: { label: '退回补充', type: 'info' },
  REVOKED: { label: '已撤销', type: 'info' },
  ON_LEAVE: { label: '休假中', type: 'warning' },
  REFERRED: { label: '转休学办理', type: 'warning' },
  COMPLETED: { label: '已销假', type: 'success' },
  ARCHIVED: { label: '已归档', type: 'info' }
}

export const requestStatusLabel = (status) => REQUEST_STATUS[status]?.label || status || '—'

export const requestStatusType = (status) => REQUEST_STATUS[status]?.type || 'info'

/** 销假记录（return_record）状态，与申请状态是两套取值，不要混用。 */
export const CHECK_IN_STATUS = {
  WAITING_COUNSELOR: { label: '待核验', type: 'warning' },
  FOLLOW_UP: { label: '跟进中', type: 'info' },
  COMPLETED: { label: '已销假', type: 'success' }
}

export const checkInStatusLabel = (status) => CHECK_IN_STATUS[status]?.label || status || '—'

export const checkInStatusType = (status) => CHECK_IN_STATUS[status]?.type || 'info'
