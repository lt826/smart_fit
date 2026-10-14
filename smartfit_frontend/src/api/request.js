import axios from 'axios'
import { ElMessage } from 'element-plus'

const TOKEN_KEY = 'smartfit_token'

const request = axios.create({
  baseURL: '/api',
  timeout: 10000,
})

// 请求拦截:自动携带 Bearer token(与后端 sa-token.token-prefix 对应)
request.interceptors.request.use(config => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截:统一解包 Result{code,message,data}
// 约定:HTTP 200 + code=0 为成功;业务错误走 HTTP 200 + code!=0;认证失败走 HTTP 401
request.interceptors.response.use(
  async response => {
    const res = response.data
    // blob文件流(Excel导出/模板下载)直接透传给调用方
    if (res instanceof Blob) {
      // 后端业务错误以JSON返回时会被包成Blob,解析出错误信息
      if (res.type.includes('json')) {
        const text = await res.text().catch(() => '')
        try {
          const j = JSON.parse(text)
          ElMessage.error(j.message || '请求失败')
          return Promise.reject(new Error(j.message || 'Error'))
        } catch {
          return res
        }
      }
      return res
    }
    if (res.code === 0) {
      return res.data
    }
    ElMessage.error(res.message || '请求失败')
    return Promise.reject(new Error(res.message || 'Error'))
  },
  error => {
    const status = error.response?.status
    if (status === 401) {
      localStorage.removeItem(TOKEN_KEY)
      if (!window.location.pathname.startsWith('/login')) {
        ElMessage.error('未登录或登录已过期，请重新登录')
        window.location.href = '/login'
      }
    } else if (status === 403) {
      ElMessage.error('无权限执行此操作')
    } else {
      // blob请求的错误响应也是Blob,读不出字段时按网络异常处理
      const data = error.response?.data
      const msg = data instanceof Blob ? null : data?.message
      ElMessage.error(msg || '网络异常，请稍后重试')
    }
    return Promise.reject(error)
  },
)

export { TOKEN_KEY }
export default request
