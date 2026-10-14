<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CalendarRange, Sparkles, Wand2 } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { generateSlots, getSlotTemplates, smartScheduleGenerate } from '@/api/admin'

const weekdayText = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const typeText = { group: '团课', pt: '私教', venue: '场地' }

const loading = ref(false)
const generating = ref(false)
const templates = ref([])

const coachNote = computed(() => '') // 预留:显示教练名(需要联表,当前演示数据为场地模板)

async function load() {
  loading.value = true
  try {
    templates.value = await getSlotTemplates()
  } finally {
    loading.value = false
  }
}

const scheduling = ref(false)

async function handleSmartSchedule() {
  try {
    await ElMessageBox.confirm(
      '系统将为未来 7 天的团课自动排期（每课每天至多 1 节），并按专长推荐教练发送邀请；教练接受后场次立即上架，拒绝或超时自动顺延下一位。',
      '智能排课',
      { confirmButtonText: '开始排课', cancelButtonText: '取消', type: 'info' },
    )
  } catch {
    return
  }
  scheduling.value = true
  try {
    const res = await smartScheduleGenerate()
    ElMessage.success(`已生成 ${res.drafts} 个排课草案并通知首位教练（跳过已有排期 ${res.skippedExisting} 天次）`)
  } finally {
    scheduling.value = false
  }
}

async function handleGenerate() {
  generating.value = true
  try {
    const count = await generateSlots()
    if (count > 0) {
      ElMessage.success(`生成完成，新增 ${count} 个场次`)
    } else {
      ElMessage.info('未来 7 天场次已全部存在，本次新增 0 条（幂等）')
    }
  } finally {
    generating.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="tpl-page">
    <PageHeader
      dark
      title="时段模板"
      subtitle="每周重复的排课规则，系统据此批量生成未来场次"
    >
      <el-button type="primary" :loading="scheduling" @click="handleSmartSchedule">
        <Wand2 :size="14" style="margin-right: 5px" />
        智能排课
      </el-button>
      <el-button plain :loading="generating" @click="handleGenerate">
        <Sparkles :size="14" style="margin-right: 5px" />
        生成未来 7 天场次
      </el-button>
    </PageHeader>

    <div class="tpl-card">
      <div class="tpl-head">
        <CalendarRange :size="17" :stroke-width="1.9" class="tpl-head-icon" />
        <span>模板清单（{{ templates.length }} 条）</span>
        <span class="tpl-head-hint">每天凌晨 1 点自动滚动生成；手动触发幂等，不会产生重复场次</span>
      </div>
      <el-table :data="templates" v-loading="loading" style="width: 100%">
        <el-table-column label="资源" min-width="180">
          <template #default="{ row }">
            <span class="tpl-res">{{ row.resourceName }}</span>
            <el-tag
              :type="row.resourceType === 'group' ? 'danger' : row.resourceType === 'pt' ? 'warning' : 'info'"
              effect="plain"
              size="small"
              round
              style="margin-left: 8px"
            >
              {{ typeText[row.resourceType] || row.resourceType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="重复星期" width="110">
          <template #default="{ row }">{{ weekdayText[row.weekday - 1] }}</template>
        </el-table-column>
        <el-table-column label="时间段" width="150">
          <template #default="{ row }">
            <span class="tnum">{{ row.startTime.slice(0, 5) }} - {{ row.endTime.slice(0, 5) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="容量" width="90">
          <template #default="{ row }">{{ row.capacity }} 人</template>
        </el-table-column>
        <el-table-column label="基准价" width="110">
          <template #default="{ row }">￥{{ Number(row.basePrice).toFixed(0) }}</template>
        </el-table-column>
        <el-table-column label="教练ID" width="90">
          <template #default="{ row }">{{ row.coachId ?? '—' }}</template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.tpl-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.tpl-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.tpl-head {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #e8eaee;
  font-size: 14px;
  font-weight: 700;
  margin-bottom: 12px;
}

.tpl-head-icon {
  color: var(--sf-accent);
}

.tpl-head-hint {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  color: #667080;
}

.tpl-res {
  color: #d6dae1;
  font-weight: 600;
}

/* 暗色表格适配 */
.tpl-card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}
</style>
