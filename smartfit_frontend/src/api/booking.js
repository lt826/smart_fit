import request from './request'

/** 预约场次(venue类需携带courtNo场地号) */
export const createBooking = (slotId, courtNo) =>
  request.post('/bookings', { slotId, courtNo: courtNo ?? undefined })

/** 场地号占用情况(venue类预约选号) */
export const getCourtMap = slotId => request.get(`/bookings/slots/${slotId}/courts`)

/** 我的预约分页,可按状态筛选 */
export const getMyBookings = params => request.get('/bookings/my', { params })

/** 待支付单余额支付 */
export const payBooking = id => request.post(`/bookings/${id}/pay`)

/** 取消预约(已支付退回余额) */
export const cancelBooking = id => request.post(`/bookings/${id}/cancel`)

/** 删除自己的终态预约(软删除) */
export const hideBooking = id => request.delete(`/bookings/${id}`)

/** 教练:待我确认的预约 */
export const getCoachPending = () => request.get('/bookings/coach-pending')

/** 管理员:待审核的场地预约 */
export const getAdminPending = () => request.get('/bookings/admin-pending')

/** 审核 CONFIRM/REJECT */
export const auditBooking = (id, action, comment) =>
  request.post(`/bookings/${id}/audit`, { action, comment })

/* ===== 核销与评价 ===== */

/** 教练待核销列表 */
export const getPendingCheckins = () => request.get('/coach/checkins')

/** 场次核销名单:已核销+未到 */
export const getRoster = slotId => request.get('/coach/checkins/roster', { params: { slotId } })

/** 输码核销 */
export const checkinByCode = code => request.post('/coach/checkins/by-code', { code })

/** 列表点选核销 */
export const checkinById = bookingId => request.post(`/coach/checkins/${bookingId}`)

/** 会员评价预约单 */
export const reviewBooking = (bookingId, score, content) =>
  request.post(`/bookings/${bookingId}/review`, { score, content })

/** 教练的被评列表 */
export const getCoachReviews = () => request.get('/coach/reviews')

/** 会员的已评价列表 */
export const getMyReviews = () => request.get('/my/reviews')
