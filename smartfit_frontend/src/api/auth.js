import request from './request'

/** 登录:返回 {token, user} */
export const login = data => request.post('/auth/login', data)

/** 注册(注册即普通会员) */
export const register = data => request.post('/auth/register', data)

/** 登出 */
export const logout = () => request.post('/auth/logout')

/** 当前登录用户信息 */
export const getMe = () => request.get('/auth/me')

/** 修改自己的密码(验证旧密码) */
export const changePassword = data => request.post('/auth/change-password', data)

/** 修改昵称/头像 */
export const updateProfile = data => request.post('/auth/profile', data)

/** 上传图片(头像/封面),返回 {url} */
export const uploadImage = file => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/upload/image', form, { headers: { 'Content-Type': 'multipart/form-data' } })
}
