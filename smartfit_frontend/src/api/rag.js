import request from './request'

/** RAG问答:返回{answer,citations,isRefused,hitDetail,elapsedMs} */
export const askRag = question => request.post('/rag/ask', { question }, { timeout: 60000 })

/** AI健身计划(VIP) */
export const generatePlan = (goal, weeklyDays) =>
  request.post('/rag/plan', { goal, weeklyDays }, { timeout: 120000 })

/** 检索测试(管理员):返回全部召回得分 */
export const searchTest = question => request.post('/rag/search-test', { question })

/** 知识库文档列表 */
export const getKbDocuments = () => request.get('/rag/documents')

/** 文档的分块内容(管理员查看) */
export const getKbChunks = id => request.get(`/rag/documents/${id}/chunks`)

/** 上传文档(走完整管线,含embedding向量化,耗时较长) */
export const uploadKbDocument = data =>
  request.post('/rag/documents', data, { timeout: 120000 })

/** 删除文档 */
export const deleteKbDocument = id => request.delete(`/rag/documents/${id}`)
