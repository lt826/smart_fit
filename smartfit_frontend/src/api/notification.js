import request from './request'

/** 我的通知分页,按类型筛选 */
export const getNotifications = params => request.get('/notifications/my', { params })

/** 未读数 */
export const getUnreadCount = () => request.get('/notifications/unread-count')

/** 单条已读 */
export const markRead = id => request.post(`/notifications/${id}/read`)

/** 全部已读 */
export const markAllRead = () => request.post('/notifications/read-all')

/** 删除自己的通知 */
export const deleteNotification = id => request.delete(`/notifications/${id}`)
