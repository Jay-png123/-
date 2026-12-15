import request from './request'

export const login = (data) => request.post('/auth/login', data)
export const listTypes = () => request.get('/types')

export const myRequests = (params) => request.get('/requests/mine', { params })
export const mySummary = () => request.get('/requests/mine/summary')
/** 本学期本人 vs 同班（只返回三项指标、班均与相对位置，不含他人明细）。 */
export const myComparison = () => request.get('/requests/mine/comparison')
export const routePreview = (params) => request.get('/requests/route-preview', { params })
export const pendingRequests = (params) => request.get('/requests/pending', { params })
export const handledRequests = (params) => request.get('/requests/handled', { params })
export const requestDetail = (id) => request.get(`/requests/${id}`)
export const requestSteps = (id) => request.get(`/requests/${id}/steps`)
// 相似申请提示（请假原因查重）：仅当前节点审批人可用，返回分值与脱敏元信息
export const similarRequests = (id) => request.get(`/requests/${id}/similar`)
export const submitRequest = (data) => request.post('/requests', data)
export const resubmitRequest = (id, data) => request.post(`/requests/${id}/resubmit`, data)
export const approveRequest = (id, data) => request.post(`/requests/${id}/approve`, data)
export const revokeRequest = (id) => request.post(`/requests/${id}/revoke`)
export const checkInRequest = (id, data) => request.post(`/requests/${id}/check-in`, data)
export const checkInOnBehalf = (id, data) => request.post(`/requests/${id}/check-in/on-behalf`, data)
export const verifyCheckInRequest = (id, data) => request.post(`/requests/${id}/check-in/verify`, data)
export const overdueReviewRequest = (id, data) => request.post(`/requests/${id}/check-in/overdue-review`, data)
export const checkInProgress = (id) => request.get(`/requests/${id}/check-in`)
export const checkInPending = (params) => request.get('/requests/check-in/pending', { params })
export const checkInOverdue = (params) => request.get('/requests/check-in/overdue', { params })
export const archiveRequest = (id) => request.post(`/requests/${id}/archive`)

// ---- 附件：上传 / 列表 / 受控下载 ----
export const uploadAttachment = (requestId, file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/requests/${requestId}/attachments`, form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export const listAttachments = (requestId) => request.get(`/requests/${requestId}/attachments`)

export const fetchAttachmentBlob = (id) =>
  request.get(`/attachments/${id}`, { responseType: 'blob' })

export const previewAttachmentBlob = (id) =>
  request.get(`/attachments/${id}/preview`, { responseType: 'blob' })
