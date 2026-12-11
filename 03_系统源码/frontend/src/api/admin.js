import request from './request'

/** 待归档（已销假）申请 */
export const listArchivable = (params) => request.get('/admin/archivable', { params })

/** 审计日志 */
export const listAuditLogs = (params) => request.get('/admin/audit-logs', { params })

/** 审计动作前缀选项 */
export const listAuditActions = () => request.get('/admin/audit-actions')

/** 账号列表 */
export const listUsers = (params) => request.get('/admin/users', { params })
export const setUserEnabled = (id, enabled) => request.post(`/admin/users/${id}/enabled`, { enabled })
export const changeUserRole = (id, roleCode) => request.post(`/admin/users/${id}/role`, { roleCode })
export const changeUserScope = (id, data) => request.post(`/admin/users/${id}/scope`, data)

/** 组织（学院/班级） */
export const listOrg = () => request.get('/admin/org')

/** 假别 */
export const listLeaveTypes = () => request.get('/admin/leave-types')
export const setLeaveTypeEnabled = (id, enabled) => request.post(`/admin/leave-types/${id}/enabled`, { enabled })

/** 审批规则 */
export const listApprovalRules = () => request.get('/admin/approval-rules')
export const updateApprovalRule = (id, data) => request.post(`/admin/approval-rules/${id}`, data)

/** 统计与导出 */
export const getStats = (params) => request.get('/admin/stats', { params })
export const fetchExport = (params) => request.get('/admin/export', { params, responseType: 'blob' })

/** 统计明细：按班级/学生下钻的申请记录（履职字段） */
export const statsRequests = (params) => request.get('/admin/stats/requests', { params })

/** 个人受限视图：次数/天数/假别构成/最近时间 */
export const statsStudent = (studentId, params) => request.get('/admin/stats/student', { params: { studentId, ...params } })
