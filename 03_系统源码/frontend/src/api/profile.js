import request from './request'

/** 本人信息（含角色、数据范围、承担课程） */
export const getProfile = () => request.get('/profile')

/** 修改密码 */
export const changePassword = (oldPassword, newPassword) =>
  request.post('/profile/password', { oldPassword, newPassword })

/** 侧边菜单红点计数 */
export const getBadges = () => request.get('/badges')
