import request from './request'

/** 加入候补 */
export const joinWaitlist = slotId => request.post('/waitlist', { slotId })

/** 取消候补 */
export const cancelWaitlist = slotId => request.delete(`/waitlist/${slotId}`)

/** 我正在候补的场次id列表 */
export const getMyWaitlist = () => request.get('/waitlist/mine')
