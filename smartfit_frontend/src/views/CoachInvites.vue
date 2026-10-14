<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { BadgeCheck, CalendarClock, XCircle } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { acceptInvite, getMyInvites, rejectInvite } from '@/api/coach'

const loading = ref(false)
const list = ref([])
const acting = ref(0)

async function load() {
  loading.value = true
  try {
    list.value = await getMyInvites()
  } finally {
    loading.value = false
  }
}

async function onAccept(item) {
  acting.value = item.id
  try {
    await acceptInvite(item.id)
    ElMessage.success(`已接受《${item.resourceName}》，场次已上架`)
    await load()
  } finally {
    acting.value = 0
  }
}

async function onReject(item) {
  acting.value = item.id
  try {
    await rejectInvite(item.id)
    ElMessage.info('已拒绝，系统将顺延给其他教练')
    await load()
  } finally {
    acting.value = 0
  }
}

function dt(v) {
  return v ? v.slice(5, 16).replace('T', ' ') : ''
}
function hm(v) {
  return v ? v.slice(11, 16) : ''
}

onMounted(load)
</script>

<template>
  <div class="invite-page">
    <PageHeader dark title="排课邀请" subtitle="系统按专长为您推荐的排课单，接受后立即上架开放预约" />

    <div v-loading="loading" class="invite-list">
      <div v-if="!list.length && !loading" class="empty">
        <CalendarClock :size="34" :stroke-width="1.4" />
        <p>暂无待响应的排课邀请</p>
        <span>管理员发起智能排课后，匹配专长的邀请会出现在这里</span>
      </div>

      <div v-for="it in list" :key="it.id" class="invite-card">
        <div class="inv-main">
          <div class="inv-name-line">
            <b class="inv-name">{{ it.resourceName }}</b>
            <el-tag effect="dark" size="small" round type="warning">第{{ it.seq }}顺位推荐</el-tag>
          </div>
          <div class="inv-meta">
            <span><CalendarClock :size="13" />{{ dt(it.startTime) }} - {{ hm(it.endTime) }}</span>
            <span>容量 {{ it.capacity }} 人</span>
            <span>￥{{ Number(it.basePrice).toFixed(0) }}/人</span>
          </div>
          <div class="inv-expire">请在 {{ dt(it.expireAt) }} 前响应，超时将自动顺延给其他教练</div>
        </div>
        <div class="inv-actions">
          <el-button type="primary" :loading="acting === it.id" @click="onAccept(it)">
            <BadgeCheck :size="14" style="margin-right: 4px" />接受
          </el-button>
          <el-button plain :loading="acting === it.id" @click="onReject(it)">
            <XCircle :size="14" style="margin-right: 4px" />拒绝
          </el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.invite-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}
.invite-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 160px;
}
.invite-card {
  display: flex;
  align-items: center;
  gap: 18px;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 20px;
}
.inv-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.inv-name-line {
  display: flex;
  align-items: center;
  gap: 10px;
}
.inv-name {
  font-size: 15.5px;
  color: #f2f4f7;
}
.inv-meta {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: #98a1af;
}
.inv-meta span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.inv-expire {
  font-size: 11.5px;
  color: #667080;
}
.inv-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 60px 0;
  color: #667080;
}
.empty p {
  margin: 0;
  font-size: 14px;
  color: #8a92a0;
}
.empty span {
  font-size: 12px;
}
</style>
