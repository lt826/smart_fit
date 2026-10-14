<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChevronDown as ChevronDownIcon, Search } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { saveBlob } from '@/api/download'
import {
  changeUserStatus,
  getUsers,
  resetUserPassword,
  updateUser,
  downloadUserTemplate, exportUsers, importUsers } from '@/api/admin'

const roleText = { member: '会员', coach: '教练', admin: '管理员' }
const roleTag = { member: 'primary', coach: 'warning', admin: 'danger' }
const levelText = { 0: '普通', 1: 'VIP' }

const roleOptions = [
  { value: '', label: '全部角色' },
  { value: 'member', label: '会员' },
  { value: 'coach', label: '教练' },
  { value: 'admin', label: '管理员' },
]

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, role: '', status: null, keyword: '' })


/* ===== Excel导入导出 ===== */
const exporting = ref(false)
const importVisible = ref(false)
const importing = ref(false)
const importResult = ref(null)
const importFile = ref(null)

async function onExport() {
  exporting.value = true
  try {
    const blob = await exportUsers({
      role: query.role || undefined,
      keyword: query.keyword || undefined,
    })
    saveBlob(blob, `用户列表_${new Date().toISOString().slice(0, 10)}.xlsx`)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  } finally {
    exporting.value = false
  }
}

async function onDownloadTemplate() {
  try {
    const blob = await downloadUserTemplate()
    saveBlob(blob, '用户导入模板.xlsx')
  } catch (e) {
    ElMessage.error('模板下载失败')
  }
}

async function onImport() {
  if (!importFile.value) {
    ElMessage.warning('请先选择xlsx文件')
    return
  }
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await importUsers(importFile.value)
    ElMessage.success(`导入完成：新建 ${importResult.value.created} 人` + (importResult.value.skipped.length ? `，跳过 ${importResult.value.skipped.length} 行` : ''))
    await load()
  } finally {
    importing.value = false
  }
}

function onFileChange(uploadFile) {
  importFile.value = uploadFile.raw
}

async function load() {
  loading.value = true
  try {
    const data = await getUsers({
      page: query.page,
      size: query.size,
      role: query.role || undefined,
      status: query.status ?? undefined,
      keyword: query.keyword || undefined,
    })
    list.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

/* ===== 编辑弹窗 ===== */
const editVisible = ref(false)
const submitting = ref(false)
const editRef = ref()
const editForm = reactive({ id: null, nickname: '', phone: '', role: 'member' })
const editRules = {
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' },
  ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
}

function openEdit(row) {
  Object.assign(editForm, { id: row.id, nickname: row.nickname, phone: row.phone, role: row.role })
  editVisible.value = true
}

function submitEdit() {
  editRef.value.validate(async valid => {
    if (!valid) return
    submitting.value = true
    try {
      await updateUser(editForm.id, {
        nickname: editForm.nickname,
        phone: editForm.phone,
        role: editForm.role,
      })
      ElMessage.success('保存成功')
      editVisible.value = false
      await load()
    } finally {
      submitting.value = false
    }
  })
}

/* ===== 快捷操作 ===== */
async function onToggleStatus(row) {
  const target = row.status === 1 ? 0 : 1
  await ElMessageBox.confirm(
    `确定${target === 0 ? '禁用' : '启用'}「${row.nickname}」吗？${target === 0 ? '禁用后将立即被踢下线。' : ''}`,
    target === 0 ? '禁用账号' : '启用账号',
    { type: 'warning', confirmButtonText: '确定', cancelButtonText: '取消' },
  ).then(async () => {
    await changeUserStatus(row.id, target)
    ElMessage.success(target === 0 ? '已禁用' : '已启用')
    await load()
  }).catch(() => {})
}

function onResetPwd(row) {
  ElMessageBox.prompt('输入新密码（6-32位，重置后该账号需重新登录）', `重置「${row.nickname}」的密码`, {
    confirmButtonText: '重置',
    cancelButtonText: '取消',
    inputType: 'password',
    inputPattern: /^.{6,32}$/,
    inputErrorMessage: '密码长度需在6-32之间',
  }).then(async ({ value }) => {
    await resetUserPassword(row.id, value)
    ElMessage.success('密码已重置')
  }).catch(() => {})
}

function onCommand(cmd, row) {
  if (cmd === 'resetPwd') onResetPwd(row)
  else if (cmd === 'disable') onToggleStatus(row)
  else if (cmd === 'enable') onToggleStatus(row)
}

onMounted(load)
</script>

<template>
  <div class="users-page">
    <PageHeader dark title="用户管理" subtitle="账号、角色与会员信息统一管理" />

    <!-- 筛选 -->
    <div class="filter-bar">
      <div class="type-tabs">
        <button
          v-for="r in roleOptions"
          :key="r.value"
          class="type-tab"
          :class="{ active: query.role === r.value }"
          type="button"
          @click="(query.role = r.value), search()"
        >
          {{ r.label }}
        </button>
      </div>
      <div class="search-box">
        <el-input
          v-model="query.keyword"
          placeholder="搜索用户名 / 昵称"
          :prefix-icon="Search"
          clearable
          @keyup.enter="search"
        />
        <el-button type="primary" @click="search">搜索</el-button>
        <el-button plain :loading="exporting" @click="onExport">导出Excel</el-button>
        <el-button plain @click="importVisible = true">导入用户</el-button>
      </div>
    </div>

    <div class="users-card">
      <el-table :data="list" v-loading="loading" style="width: 100%">
        <el-table-column label="头像" width="70" align="center">
          <template #default="{ row }">
            <img v-if="row.avatar" :src="row.avatar" class="u-avatar-img" alt="" />
            <span v-else class="u-avatar">{{ (row.nickname || '?')[0] }}</span>
          </template>
        </el-table-column>
        <el-table-column label="昵称" min-width="110">
          <template #default="{ row }">
            <span class="u-name">{{ row.nickname }}</span>
          </template>
        </el-table-column>
        <el-table-column label="用户名" min-width="130">
          <template #default="{ row }">
            <span class="u-username">{{ row.username }}</span>
          </template>
        </el-table-column>
        <el-table-column label="角色" width="90">
          <template #default="{ row }">
            <el-tag :type="roleTag[row.role]" effect="dark" size="small" round>{{ roleText[row.role] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="会员信息" min-width="150">
          <template #default="{ row }">
            <template v-if="row.role === 'member'">
              <div class="u-member">
                <el-tag :type="row.level === 1 ? 'warning' : 'info'" effect="plain" size="small">
                  {{ levelText[row.level] }}
                </el-tag>
              </div>
              <div class="u-credit">信用分 {{ row.creditScore }}</div>
            </template>
            <template v-else-if="row.role === 'coach'">
              <div class="u-member">
                <el-tag :type="row.tier === 1 ? 'warning' : 'info'" effect="plain" size="small">
                  {{ row.tier === 1 ? '金牌教练' : '普通教练' }}
                </el-tag>
                <span class="u-score">{{ row.coachScore != null ? row.coachScore + ' / 10' : '暂无评分' }}</span>
              </div>
            </template>
            <span v-else class="u-credit">—</span>
          </template>
        </el-table-column>
        <el-table-column label="手机号" width="130">
          <template #default="{ row }">{{ row.phone }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="dark" size="small" round>
              {{ row.status === 1 ? '正常' : '已禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
            <el-dropdown trigger="click" @command="cmd => onCommand(cmd, row)">
              <el-button size="small" text type="primary">
                更多<el-icon style="margin-left: 2px"><component :is="ChevronDownIcon" /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="resetPwd">重置密码</el-dropdown-item>
                  <el-dropdown-item divided :command="row.status === 1 ? 'disable' : 'enable'">
                    {{ row.status === 1 ? '禁用账号' : '启用账号' }}
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.size"
        :total="total"
        layout="prev, pager, next, total"
        class="pager"
        @current-change="load"
      />
    </div>

    <!-- 编辑弹窗 -->
    <el-dialog v-model="editVisible" title="编辑用户" width="420px">
      <el-form ref="editRef" :model="editForm" :rules="editRules" label-position="top">
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="editForm.nickname" maxlength="50" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="editForm.phone" maxlength="11" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-radio-group v-model="editForm.role">
            <el-radio-button value="member">会员</el-radio-button>
            <el-radio-button value="coach">教练</el-radio-button>
            <el-radio-button value="admin">管理员</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitEdit">保 存</el-button>
      </template>
    </el-dialog>
  
    <!-- 导入用户弹窗 -->
    <el-dialog v-model="importVisible" title="批量导入用户" width="560px">
      <div class="imp-tips">
        <p>1. 先 <el-link type="primary" :underline="false" @click="onDownloadTemplate">下载导入模板</el-link>，按模板列填写</p>
        <p>2. 用户名、手机号必填；角色填「会员」或「教练」（默认会员）；初始密码统一为 123456</p>
        <p>3. 与库内或文件内重复的用户名/手机号将自动跳过并在结果中列出原因</p>
      </div>
      <el-upload
        drag
        :auto-upload="false"
        :limit="1"
        accept=".xlsx"
        :on-change="onFileChange"
        :on-remove="() => (importFile = null)"
      >
        <div class="el-upload__text">将 xlsx 文件拖到此处，或<em>点击选择</em></div>
      </el-upload>
      <div v-if="importResult" class="imp-result">
        <p>新建 <b>{{ importResult.created }}</b> 人，跳过 <b>{{ importResult.skipped.length }}</b> 行</p>
        <div v-if="importResult.skipped.length" class="imp-skipped">
          <div v-for="sk in importResult.skipped" :key="sk.line">第{{ sk.line }}行 · {{ sk.username || '(空)' }}：{{ sk.reason }}</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importFile" @click="onImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.users-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.type-tabs { display: flex; gap: 8px; }
.type-tab {
  padding: 7px 16px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.type-tab.active {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}
.search-box { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.search-box :deep(.el-input) { width: 220px; }
.search-box :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
}

.users-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.u-cell { display: flex; align-items: center; gap: 10px; }
.u-avatar-img {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  object-fit: cover;
  vertical-align: middle;
}
.u-avatar {
  width: 34px; height: 34px;
  border-radius: 9px;
  background: rgba(255, 91, 46, 0.15);
  color: #ff8f6f;
  font-weight: 700;
  display: flex; align-items: center; justify-content: center;
  font-size: 13px;
}
.u-name { color: #e8eaee; font-weight: 600; font-size: 13.5px; }
.u-username { color: #7ec8ff; font-size: 12.5px; font-family: 'JetBrains Mono', Consolas, monospace; letter-spacing: 0.2px; }
.u-member { display: flex; align-items: center; gap: 8px; }
.u-score { color: #ffb86b; font-size: 13px; font-weight: 600; }
.u-credit { color: #7a8494; font-size: 11.5px; margin-top: 3px; }

.pager { margin-top: 14px; justify-content: flex-end; }

.users-card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}

/* 导入弹窗 */
.imp-tips p {
  margin: 0 0 6px;
  font-size: 12.5px;
  color: #8a92a0;
  line-height: 1.7;
}
.imp-result {
  margin-top: 12px;
  font-size: 13px;
  color: #e8eaee;
}
.imp-skipped {
  margin-top: 6px;
  max-height: 140px;
  overflow-y: auto;
  font-size: 12px;
  color: #ff8f6f;
  line-height: 1.8;
}
</style>
