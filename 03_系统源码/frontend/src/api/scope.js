import request from './request'

/** 职责工作台：可见班级列表（在册/在假/待审计数）。 */
export const scopeClasses = (params) => request.get('/scope/classes', { params })

/** 班级名册：学生状态与履职字段。 */
export const scopeClassStudents = (classId, params) =>
  request.get(`/scope/classes/${classId}/students`, { params })

/** 组织层级树：学院 → 专业 → 班级，每级带在册 / 在假 / 待审计数。 */
export const scopeTree = (params) => request.get('/scope/tree', { params })

/** 四级视角学生明细：学院 / 专业 / 班级 / 学生个人任选一级。 */
export const scopeStudents = (params) => request.get('/scope/students', { params })

/** 个人视角：某个学生本人的请假记录。 */
export const scopeStudentLeaves = (studentId, params) =>
  request.get(`/scope/students/${studentId}/leaves`, { params })
