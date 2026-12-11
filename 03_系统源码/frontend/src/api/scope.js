import request from './request'

/** 职责工作台：可见班级列表（在册/在假/待审计数）。 */
export const scopeClasses = (params) => request.get('/scope/classes', { params })

/** 班级名册：学生状态与履职字段。 */
export const scopeClassStudents = (classId, params) =>
  request.get(`/scope/classes/${classId}/students`, { params })
