import request from './request'

export const listNotifications = (params) => request.get('/notifications', { params })
export const unreadNotificationCount = () => request.get('/notifications/unread-count')
export const markNotificationRead = (id) => request.post(`/notifications/${id}/read`)
export const markAllNotificationsRead = () => request.post('/notifications/read-all')
