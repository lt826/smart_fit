import request from './request'

/** 管理端核心指标 */
export const getOverview = () => request.get('/stats/admin/overview')

/** 近N天预约趋势 */
export const getTrend = (days = 14) => request.get('/stats/admin/trend', { params: { days } })

/** 时段热度 */
export const getHourlyHeat = () => request.get('/stats/admin/hourly-heat')

/** 教练榜 */
export const getCoachRank = () => request.get('/stats/admin/coach-rank')

/** 课程/资源热度榜 */
export const getResourceRank = () => request.get('/stats/admin/resource-rank')

/** 个人统计(会员/教练工作台卡片) */
export const getMyStats = () => request.get('/stats/my')

/** 今日场次速览(全部资源) */
export const getTodaySessions = (limit = 8) => request.get('/stats/today-sessions', { params: { limit } })
