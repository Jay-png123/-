import request from './request'

/** 任课教师：我的课程与当天请假学生 */
export const getTeacherSchedule = (date) => request.get('/duty/teacher/schedule', { params: { date } })

/** 查寝人员：全校房间与住宿学生，可按区/栋/层/姓名学号检索 */
export const getDormRooms = (params) => request.get('/duty/dorm/rooms', { params })

/** 查寝人员：四级定位筛选项（区/栋/层） */
export const getDormFilters = () => request.get('/duty/dorm/filters')

/** 考勤人员：职责班级当天的批准状态与有效时间 */
export const getAttendanceLeaves = (date) => request.get('/duty/attendance/leaves', { params: { date } })

/** 考勤人员：可见范围内的专业、年级筛选项 */
export const getAttendanceFilters = () => request.get('/duty/attendance/filters')

/** 考勤人员：班级总览（在册/在假/待审），可按专业、年级、关键字过滤 */
export const getAttendanceClasses = (params) => request.get('/duty/attendance/classes', { params })
