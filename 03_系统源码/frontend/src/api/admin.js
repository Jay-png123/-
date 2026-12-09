import request from './request'

/** 待归档（已销假）申请 */
export const listArchivable = (params) => request.get('/admin/archivable', { params })

/** 审计日志 */
export const listAuditLogs = (params) => request.get('/admin/audit-logs', { params })

/** 审计动作前缀选项 */
export const listAuditActions = () => request.get('/admin/audit-actions')
