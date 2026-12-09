import request from './request'

/** 任课教师：我的课程与当天请假学生 */
export const getTeacherSchedule = (date) => request.get('/duty/teacher/schedule', { params: { date } })

/** 查寝人员：我的楼栋房间与当天不在寝学生 */
export const getDormRooms = (date) => request.get('/duty/dorm/rooms', { params: { date } })
