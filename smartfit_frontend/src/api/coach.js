import request from './request'

/** 我的场次列表(教练) */
export const getMySlots = () => request.get('/coach/slots')

/** 发布场次(排班) */
export const publishSlot = data => request.post('/coach/slots', data)

/** 取消自己的场次 */
export const cancelMySlot = id => request.post(`/coach/slots/${id}/cancel`)

/** 删除自己已结束/已取消的场次(软删除) */
export const hideMySlot = id => request.post(`/coach/slots/${id}/hide`)

/** 一键清理全部已结束/已取消场次,返回清理条数 */
export const clearEndedSlots = () => request.post('/coach/slots/clear-ended')

/* ===== 智能排课邀请 ===== */

/** 我的待响应排课邀请 */
export const getMyInvites = () => request.get('/smart-schedule/invites')

/** 接受邀请(场次立即上架) */
export const acceptInvite = id => request.post(`/smart-schedule/invites/${id}/accept`)

/** 拒绝邀请(系统顺延下一位教练) */
export const rejectInvite = id => request.post(`/smart-schedule/invites/${id}/reject`)
