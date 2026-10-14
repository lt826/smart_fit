import request from './request'

/** 资源组合分页:{page,size,type,status,keyword} */
export const getResources = params => request.get('/resources', { params })

/** 资源详情 */
export const getResourceDetail = id => request.get(`/resources/${id}`)

/** 某资源的场次列表:{startDate,endDate} 默认未来7天 */
export const getResourceSlots = (id, params) => request.get(`/resources/${id}/slots`, { params })

/** 未来7天全部团课场次(跨资源) */
export const getGroupWeek = () => request.get('/resources/group-week')
