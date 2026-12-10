import request from './request'

/** 任课教师：我的课程与当天请假学生 */
export const getTeacherSchedule = (date) => request.get('/duty/teacher/schedule', { params: { date } })

/** 查寝人员：我的楼栋房间与当天不在寝学生 */
export const getDormRooms = (date) => request.get('/duty/dorm/rooms', { params: { date } })

/** 查寝人员：随机抽查指定人数的住宿学生及请假状态 */
export const getDormSpotCheck = (date, size) => request.get('/duty/dorm/spot-check', { params: { date, size } })

/** 考勤人员：职责班级当天的批准状态与有效时间 */
export const getAttendanceLeaves = (date) => request.get('/duty/attendance/leaves', { params: { date } })
