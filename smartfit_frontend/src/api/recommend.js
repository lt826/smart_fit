import request from './request'

/** 个性化推荐: {fallback:'cf'|'hot', items:[{resourceId,name,type,imageUrl,location,reason}]} */
export const getRecommendations = (n = 6) => request.get('/stats/recommendations', { params: { n } })
