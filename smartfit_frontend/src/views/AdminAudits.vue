<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Building2, ClipboardCheck } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { auditBooking, getAdminPending } from '@/api/booking'

const loading = ref(false)
const list = ref([])

async function load() {
  loading.value = true
  try {
    list.value = await getAdminPending()
  } finally {
    loading.value = false
  }
}

async function onConfirm(item) {
  await auditBooking(item.id, 'CONFIRM', null)
  ElMessage.success('已通过')
  await load()
}

function onReject(item) {
  ElMessageBox.prompt('驳回原因（将通知会员并退款）', '驳回预约', {
    confirmButtonText: '驳回',
    cancelButtonText: '取消',
    inputPlaceholder: '如：场地维护，请改约其他时段',
    inputValidator: v => (v && v.trim() ? true : '请填写驳回原因'),
  }).then(async ({ value }) => {
    await auditBooking(item.id, 'REJECT', value.trim())
    ElMessage.success('已驳回并退款')
    await load()
  }).catch(() => {})
}

function fmtTime(iso) {
  return iso ? iso.slice(5, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="audits-page">
    <PageHeader
      dark
      title="预约审核"
      subtitle="场地类预约由管理员审核，团课与私教由对应教练确认"
    />

    <div v-loading="loading" class="audit-list">
      <div v-if="!list.length && !loading" class="empty">暂无待审核的场地预约</div>

      <div v-for="b in list" :key="b.id" class="audit-card">
        <div class="a-main">
          <div class="a-head">
            <Building2 :size="15" class="a-icon" />
            <b>{{ b.resourceName }}</b>
            <span class="a-no">{{ b.bookingNo }}</span>
          </div>
          <div class="a-meta">
            <span>{{ fmtTime(b.startTime) }} - {{ fmtTime(b.endTime).slice(6) }}</span>
            <span>会员 #{{ b.memberId }}</span>
          </div>
        </div>
        <span class="a-price">￥{{ Number(b.payAmount).toFixed(2) }}</span>
        <div class="a-actions">
          <el-button type="primary" size="small" @click="onConfirm(b)">
            <ClipboardCheck :size="13" style="margin-right: 4px" />通过
          </el-button>
          <el-button size="small" plain type="danger" @click="onReject(b)">驳回</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.audits-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.audit-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 120px;
}

.audit-card {
  display: flex;
  align-items: center;
  gap: 18px;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 15px 18px;
}

.a-main {
  flex: 1;
  min-width: 0;
}
.a-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.a-head b {
  font-size: 15px;
  color: #e8eaee;
}
.a-icon {
  color: #7dabd8;
}
.a-no {
  font-size: 11.5px;
  color: #4d5563;
}
.a-meta {
  display: flex;
  gap: 16px;
  font-size: 12.5px;
  color: #7a8494;
}

.a-price {
  font-size: 16px;
  font-weight: 800;
  color: #ffb86b;
}

.a-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.empty {
  text-align: center;
  color: #667080;
  padding: 48px 0;
  font-size: 13.5px;
}
</style>
