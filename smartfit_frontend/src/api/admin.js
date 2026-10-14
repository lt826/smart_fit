import request from './request'

/** 时段模板列表(管理端) */
export const getSlotTemplates = () => request.get('/admin/slot-templates')

/** 手动生成未来7天场次(幂等),返回新增条数 */
export const generateSlots = () => request.post('/admin/slots/generate')

/** 新建课程资源 */
export const createResource = data => request.post('/admin/resources', data)

/** 编辑课程资源 */
export const updateResource = (id, data) => request.put(`/admin/resources/${id}`, data)

/** 删除课程资源(有排期场次时后端拒绝) */
export const deleteResource = id => request.delete(`/admin/resources/${id}`)

/* ===== 用户管理 ===== */

/** 用户分页:{role,status,keyword} */
export const getUsers = params => request.get('/admin/users', { params })

/** 编辑用户 */
export const updateUser = (id, data) => request.put(`/admin/users/${id}`, data)

/** 启用/禁用 */
export const changeUserStatus = (id, status) => request.post(`/admin/users/${id}/status`, { status })

/** 重置密码 */
export const resetUserPassword = (id, newPassword) =>
  request.post(`/admin/users/${id}/reset-password`, { newPassword })

/** 智能排课:一键生成未来7天团课草案并派单教练 */
export const smartScheduleGenerate = () => request.post('/smart-schedule/generate')

/* ===== Excel导入导出 ===== */

/** 导出用户列表Excel(blob) */
export const exportUsers = params =>
  request.get('/admin/users/export', { params, responseType: 'blob' })

/** 下载用户导入模板(blob) */
export const downloadUserTemplate = () =>
  request.get('/admin/users/import-template', { responseType: 'blob' })

/** 批量导入用户(form-data) */
export const importUsers = file => {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/admin/users/import', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
}

/** 导出预约流水Excel(blob) */
export const exportBookings = () =>
  request.get('/stats/admin/export-bookings', { responseType: 'blob' })
