<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Dumbbell, ImagePlus, Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { uploadImage } from '@/api/auth'
import { getResources } from '@/api/resource'
import { createResource, deleteResource, updateResource } from '@/api/admin'

const typeText = { group: '团课', pt: '私教', venue: '场地' }
const typeTag = { group: 'danger', pt: 'warning', venue: 'info' }
const statusText = { 1: '开放中', 2: '维护中', 0: '已下架' }
const statusTag = { 1: 'success', 2: 'warning', 0: 'info' }
const levelText = { 0: '全部会员', 1: '仅VIP' }

const loading = ref(false)
const list = ref([])

async function load() {
  loading.value = true
  try {
    const data = await getResources({ page: 1, size: 50 })
    list.value = data.records
  } finally {
    loading.value = false
  }
}

/* ===== 新建/编辑弹窗 ===== */
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref()
const editingId = ref(null) // null=新建
const form = reactive({
  name: '',
  type: 'group',
  location: '',
  description: '',
  status: 1,
  minLevel: 0,
  imageUrl: '',
})
const rules = {
  name: [{ required: true, message: '请输入资源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择类型', trigger: 'change' }],
}

function openCreate() {
  editingId.value = null
  Object.assign(form, { name: '', type: 'group', location: '', description: '', status: 1, minLevel: 0, imageUrl: '' })
  dialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    type: row.type,
    location: row.location,
    description: row.description,
    status: row.status,
    minLevel: row.minLevel,
    imageUrl: row.imageUrl,
  })
  dialogVisible.value = true
}

function submit() {
  formRef.value.validate(async valid => {
    if (!valid) return
    submitting.value = true
    try {
      if (editingId.value) {
        await updateResource(editingId.value, form)
        ElMessage.success('保存成功')
      } else {
        await createResource(form)
        ElMessage.success('创建成功，教练现在可以排这门课了')
      }
      dialogVisible.value = false
      await load()
    } finally {
      submitting.value = false
    }
  })
}

/* ===== 封面图上传 ===== */
const coverUploading = ref(false)
const coverRef = ref()

async function onCoverChange(e) {
  const file = e.target.files?.[0]
  if (!file) return
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning('图片不能超过2MB')
    return
  }
  coverUploading.value = true
  try {
    const { url } = await uploadImage(file)
    form.imageUrl = url
    ElMessage.success('封面已上传，保存后生效')
  } catch {
    // 拦截器已弹出具体错误
  } finally {
    coverUploading.value = false
    e.target.value = ''
  }
}

/* ===== 上下架 / 删除 ===== */
async function toggleStatus(row) {
  const target = row.status === 0 ? 1 : 0
  await updateResource(row.id, { ...row, status: target })
  ElMessage.success(target === 0 ? '已下架' : '已上架')
  await load()
}

function onDelete(row) {
  ElMessageBox.confirm(
    row.status === 0
      ? `确定删除「${row.name}」吗？删除后不可恢复。`
      : `「${row.name}」建议先下架再删除。确定删除吗？`,
    '删除资源',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).then(async () => {
    await deleteResource(row.id)
    ElMessage.success('已删除')
    await load()
  }).catch(() => {})
}

onMounted(load)
</script>

<template>
  <div class="res-admin-page">
    <PageHeader
      dark
      title="资源管理"
      subtitle="课程目录由管理员维护，教练排班时从这里选课"
    >
      <el-button type="primary" @click="openCreate">
        <Plus :size="14" style="margin-right: 5px" />
        新增资源
      </el-button>
    </PageHeader>

    <div class="res-card">
      <el-table :data="list" v-loading="loading" style="width: 100%">
        <el-table-column label="资源" min-width="200">
          <template #default="{ row }">
            <div class="res-cell">
              <span class="res-cover-mini">
                <Dumbbell :size="15" :stroke-width="2" />
              </span>
              <div>
                <div class="res-name">{{ row.name }}</div>
                <div class="res-loc">{{ row.location || '—' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="90">
          <template #default="{ row }">
            <el-tag :type="typeTag[row.type]" effect="dark" size="small" round>{{ typeText[row.type] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="介绍" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '—' }}</template>
        </el-table-column>
        <el-table-column label="准入" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.minLevel === 1" type="warning" effect="plain" size="small">仅VIP</el-tag>
            <span v-else class="mute">全部会员</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusTag[row.status]" effect="dark" size="small" round>{{ statusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" text :type="row.status === 0 ? 'success' : 'warning'" @click="toggleStatus(row)">
              {{ row.status === 0 ? '上架' : '下架' }}
            </el-button>
            <el-button size="small" text type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 新建/编辑弹窗 -->
    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑资源' : '新增资源'" width="440px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="资源名称" prop="name">
          <el-input v-model="form.name" placeholder="如：动感单车团课" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-radio-group v-model="form.type">
            <el-radio-button value="group">团课</el-radio-button>
            <el-radio-button value="pt">私教</el-radio-button>
            <el-radio-button value="venue">场地</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="位置" prop="location">
          <el-input v-model="form.location" placeholder="如：3号操房" maxlength="200" />
        </el-form-item>
        <el-form-item label="介绍" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="给会员看的一句话介绍" maxlength="1000" show-word-limit />
        </el-form-item>
        <el-form-item label="封面图">
          <div class="cover-row">
            <div class="cover-preview">
              <img v-if="form.imageUrl" :src="form.imageUrl" alt="封面" />
              <Dumbbell v-else :size="20" :stroke-width="1.8" />
            </div>
            <el-button size="small" :loading="coverUploading" @click="coverRef.click()">
              <ImagePlus :size="13" style="margin-right: 4px" />{{ form.imageUrl ? '更换图片' : '上传图片' }}
            </el-button>
            <el-button v-if="form.imageUrl" size="small" text type="danger" @click="form.imageUrl = ''">移除</el-button>
            <input ref="coverRef" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="onCoverChange" />
          </div>
        </el-form-item>
        <el-form-item label="准入等级" prop="minLevel">
          <el-radio-group v-model="form.minLevel">
            <el-radio-button :value="0">全部会员</el-radio-button>
            <el-radio-button :value="1">仅VIP</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio-button :value="1">开放</el-radio-button>
            <el-radio-button :value="2">维护中</el-radio-button>
            <el-radio-button :value="0">下架</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保 存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.res-admin-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.res-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.res-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.res-cover-mini {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(118deg, #1b1f27, #241a14);
  color: #ff8f6f;
}

.res-name {
  color: #e8eaee;
  font-weight: 600;
  font-size: 13.5px;
}

.res-loc {
  color: #667080;
  font-size: 11.5px;
}

.mute {
  color: #7a8494;
  font-size: 12.5px;
}

.cover-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.cover-preview {
  width: 88px;
  height: 56px;
  border-radius: 8px;
  overflow: hidden;
  background: #f0f2f5;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #b0b7c3;
}
.cover-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* 暗色表格适配 */
.res-card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}

/* 弹窗在深色页上保持白底即可(默认),无需适配 */
</style>
