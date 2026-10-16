<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Eye, FileText, Trash2, Upload } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { deleteKbDocument, getKbChunks, getKbDocuments, uploadKbDocument } from '@/api/rag'

const loading = ref(false)
const list = ref([])

const statusText = { 0: '待处理', 1: '已清洗', 2: '已切分', 3: '已入库', 4: '失败' }
const statusTag = { 0: 'info', 1: 'info', 2: 'warning', 3: 'success', 4: 'danger' }

/* 查看分块 */
const viewVisible = ref(false)
const viewLoading = ref(false)
const viewDoc = ref(null)
const chunks = ref([])

async function onView(row) {
  viewDoc.value = row
  viewVisible.value = true
  viewLoading.value = true
  try {
    chunks.value = await getKbChunks(row.id)
  } finally {
    viewLoading.value = false
  }
}

const uploadVisible = ref(false)
const uploading = ref(false)
const formRef = ref()
const form = reactive({ title: '', content: '', source: '', sourceType: '场馆规章' })
const rules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入文档内容', trigger: 'blur' }],
}

const sourceTypes = ['场馆规章', '课程说明', '器材手册', '健身知识', '行业标准']

async function load() {
  loading.value = true
  try {
    list.value = await getKbDocuments()
  } finally {
    loading.value = false
  }
}

async function submit() {
  await formRef.value.validate()
  uploading.value = true
  try {
    await uploadKbDocument(form)
    ElMessage.success('文档已上传并完成向量化')
    uploadVisible.value = false
    Object.assign(form, { title: '', content: '', source: '', sourceType: '场馆规章' })
    await load()
  } catch {
    // 拦截器已弹错误
  } finally {
    uploading.value = false
  }
}

function onDelete(row) {
  ElMessageBox.confirm(`确定删除「${row.title}」？所有分块和向量将一并清除。`, '删除文档', {
    type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消',
  }).then(async () => {
    await deleteKbDocument(row.id)
    ElMessage.success('已删除')
    await load()
  }).catch(() => {})
}

function fmt(dt) {
  return dt ? dt.slice(0, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="kb-page">
    <PageHeader dark title="知识库管理" subtitle="上传→清洗→切分→向量化→入库，全流程可视化">
      <el-button type="primary" @click="uploadVisible = true">
        <Upload :size="14" style="margin-right: 5px" />上传文档
      </el-button>
    </PageHeader>

    <div class="kb-card">
      <el-table :data="list" v-loading="loading" style="width: 100%">
        <el-table-column label="文档" min-width="220">
          <template #default="{ row }">
            <div class="doc-cell">
              <FileText :size="16" class="doc-icon" />
              <div>
                <div class="doc-title">{{ row.title }}</div>
                <div class="doc-source">{{ row.source || '—' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="100">
          <template #default="{ row }">{{ row.sourceType || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusTag[row.status]" effect="dark" size="small" round>
              {{ statusText[row.status] }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="上传时间" width="150">
          <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button size="small" text type="primary" title="查看分块" @click="onView(row)">
              <Eye :size="13" />
            </el-button>
            <el-button size="small" text type="danger" title="删除" @click="onDelete(row)">
              <Trash2 :size="13" />
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 上传弹窗 -->
    <el-dialog v-model="uploadVisible" title="上传知识文档" width="560px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="文档标题" prop="title">
          <el-input v-model="form.title" placeholder="如：场馆规章制度" maxlength="200" />
        </el-form-item>
        <el-form-item label="来源类型">
          <el-select v-model="form.sourceType" style="width: 100%">
            <el-option v-for="t in sourceTypes" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="来源说明(可选)">
          <el-input v-model="form.source" placeholder="如：智练健身官方文档" maxlength="500" />
        </el-form-item>
        <el-form-item label="文档内容" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="10"
            placeholder="粘贴纯文本内容。系统将自动清洗→切分(300字/块)→智谱embedding-3向量化→入库"
            maxlength="50000"
            show-word-limit
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="submit">
          {{ uploading ? '向量化中...' : '上传并处理' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 查看分块 -->
    <el-dialog v-model="viewVisible" width="640px" top="6vh">
      <template #header>
        <div class="view-head">
          <b>{{ viewDoc?.title }}</b>
          <span>{{ chunks.length }} 个分块 · 向量模型 {{ chunks[0]?.embeddingModel || 'embedding-3' }} · 每块即检索单元</span>
        </div>
      </template>
      <div v-loading="viewLoading" class="chunk-list">
        <div v-for="c in chunks" :key="c.id" class="chunk-item">
          <div class="chunk-tag">第 {{ c.chunkIndex + 1 }} 块 · {{ c.content.length }} 字</div>
          <p class="chunk-text">{{ c.content }}</p>
        </div>
        <div v-if="!viewLoading && !chunks.length" class="chunk-empty">暂无分块（文档可能未完成处理）</div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.kb-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.kb-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.doc-cell { display: flex; align-items: center; gap: 10px; }
.doc-icon { color: #ff8f6f; flex-shrink: 0; }

/* 查看分块弹窗 */
:deep(.el-dialog) {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.08);
}
:deep(.el-dialog__title) { color: #f2f4f7; }
.view-head { display: flex; flex-direction: column; gap: 4px; }
.view-head b { font-size: 15px; color: #f2f4f7; }
.view-head span { font-size: 12px; color: #7a8494; }
.chunk-list { max-height: 60vh; overflow-y: auto; display: flex; flex-direction: column; gap: 10px; padding-right: 4px; }
.chunk-list::-webkit-scrollbar { width: 4px; }
.chunk-list::-webkit-scrollbar-thumb { background: #333a45; border-radius: 4px; }
.chunk-item {
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid rgba(255, 255, 255, 0.07);
  border-radius: 10px;
  padding: 10px 12px;
}
.chunk-tag {
  display: inline-block;
  font-size: 10.5px;
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.1);
  border: 1px solid rgba(255, 91, 46, 0.3);
  border-radius: 999px;
  padding: 1px 9px;
  margin-bottom: 7px;
}
.chunk-text { margin: 0; font-size: 13px; line-height: 1.7; color: #c9d1dc; white-space: pre-wrap; }
.chunk-empty { padding: 30px 0; text-align: center; font-size: 13px; color: #7a8494; }
.doc-title { color: #e8eaee; font-weight: 600; font-size: 13.5px; }
.doc-source { color: #565f6e; font-size: 11.5px; }

.kb-card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}
</style>
