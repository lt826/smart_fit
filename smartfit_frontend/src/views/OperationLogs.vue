<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Search } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import request from '@/api/request'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 15, module: '', userId: null })

const modules = [
  '', '认证', '资源管理', '时段模板', '教练排班', '预约',
  '预约审核', '签到核销', '评价', '用户管理', '支付',
]

const expanded = ref([])

async function load() {
  loading.value = true
  try {
    const data = await request.get('/admin/logs', {
      params: {
        page: query.page,
        size: query.size,
        module: query.module || undefined,
        userId: query.userId || undefined,
      },
    })
    list.value = data.records
    total.value = data.total
    expanded.value = []
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function toggleExpand(row) {
  const i = expanded.value.indexOf(row.id)
  if (i >= 0) expanded.value.splice(i, 1)
  else expanded.value.push(row.id)
}

function prettyDetail(detail) {
  try {
    return JSON.stringify(JSON.parse(detail), null, 2)
  } catch {
    return detail
  }
}

function fmt(dt) {
  return dt ? dt.slice(0, 19).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="logs-page">
    <PageHeader dark title="操作日志" subtitle="写操作全程留痕：模块、动作、参数摘要与来源IP" />

    <div class="filter-bar">
      <div class="type-tabs">
        <button
          v-for="m in modules"
          :key="m"
          class="type-tab"
          :class="{ active: query.module === m }"
          type="button"
          @click="(query.module = m), search()"
        >
          {{ m || '全部模块' }}
        </button>
      </div>
      <div class="search-box">
        <el-input
          v-model.number="query.userId"
          placeholder="按操作人ID筛选"
          :prefix-icon="Search"
          clearable
          @keyup.enter="search"
        />
        <el-button type="primary" @click="search">搜索</el-button>
      </div>
    </div>

    <div class="logs-card">
      <el-table :data="list" v-loading="loading" style="width: 100%">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="detail-block">
              <pre>{{ prettyDetail(row.detail) }}</pre>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="160">
          <template #default="{ row }">
            <span class="tnum">{{ fmt(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="模块" width="100">
          <template #default="{ row }">
            <el-tag effect="plain" size="small" round>{{ row.module }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="动作" width="120">
          <template #default="{ row }">{{ row.action }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="150">
          <template #default="{ row }">
            <span v-if="row.userId">ID {{ row.userId }}</span>
            <span v-else class="mute">系统</span>
          </template>
        </el-table-column>
        <el-table-column label="来源IP" width="140">
          <template #default="{ row }">
            <span class="tnum">{{ row.ip || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="参数摘要" min-width="260">
          <template #default="{ row }">
            <span class="detail-preview">{{ row.detail?.slice(0, 80) }}{{ row.detail?.length > 80 ? '…' : '' }}</span>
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
  </div>
</template>

<style scoped>
.logs-page {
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
.type-tabs { display: flex; gap: 6px; flex-wrap: wrap; }
.type-tab {
  padding: 6px 13px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf;
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.15s;
}
.type-tab.active {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}
.search-box { display: flex; gap: 8px; width: 260px; }
.search-box :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
}

.logs-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.mute { color: #7a8494; font-size: 12.5px; }
.detail-preview {
  font-family: Consolas, monospace;
  font-size: 11.5px;
  color: #8a92a0;
}
.detail-block { padding: 6px 12px; }
.detail-block pre {
  font-family: Consolas, monospace;
  font-size: 12px;
  color: #aab2bf;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-all;
}

.pager { margin-top: 14px; justify-content: flex-end; }

.logs-card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-expanded-cell-bg-color: rgba(255, 255, 255, 0.03);
}
</style>
