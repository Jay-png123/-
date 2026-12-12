import request from './request'

/** 本人信息（含角色、数据范围、承担课程） */
export const getProfile = () => request.get('/profile')

/** 修改密码 */
export const changePassword = (oldPassword, newPassword) =>
  request.post('/profile/password', { oldPassword, newPassword })

/** 侧边菜单红点计数；后台轮询/刷新取数失败不弹全局提示，静默降级为 0。 */
export const getBadges = () => request.get('/badges', { silent: true })
