<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CalendarCheck, Clock3, MapPin, QrCode, Star } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { cancelBooking, getMyBookings, hideBooking, payBooking, reviewBooking } from '@/api/booking'

const router = useRouter()

const statusTabs = [
  { value: '', label: '全部' },
  { value: 'PENDING_PAY', label: '待支付' },
  { value: 'PENDING_AUDIT', label: '待确认' },
  { value: 'CONFIRMED', label: '已确认' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'CANCELLED', label: '已取消' },
]
const statusText = {
  PENDING_PAY: '待支付',
  PENDING_AUDIT: '待确认',
  CONFIRMED: '已确认',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  REJECTED: '已驳回',
  NOSHOW: '爽约',
}
const statusTag = {
  PENDING_PAY: 'warning',
  PENDING_AUDIT: 'primary',
  CONFIRMED: 'success',
  COMPLETED: 'success',
  CANCELLED: 'info',
  REJECTED: 'danger',
  NOSHOW: 'danger',
}
const typeText = { group: '团课', pt: '私教', venue: '场地' }

const loading = ref(false)
const list = ref([])
const activeStatus = ref('')

const now = ref(Date.now())
let tick = null
onMounted(() => {
  tick = setInterval(() => (now.value = Date.now()), 1000)
})
onBeforeUnmount(() => clearInterval(tick))

const payCountdown = computed(() => id => {
  const item = list.value.find(b => b.id === id)
  if (!item || !item.payDeadline) return ''
  const left = new Date(item.payDeadline).getTime() - now.value
  if (left <= 0) return '已超时'
  const m = Math.floor(left / 60000)
  const s = Math.floor((left % 60000) / 1000)
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

async function load() {
  loading.value = true
  try {
    const data = await getMyBookings({
      page: 1,
      size: 20,
      status: activeStatus.value || undefined,
    })
    list.value = data.records
  } finally {
    loading.value = false
  }
}

function setTab(v) {
  activeStatus.value = v
  load()
}

async function onPay(item) {
  await payBooking(item.id)
  ElMessage.success('支付成功，等待确认')
  await load()
}

function onCancel(item) {
  ElMessageBox.confirm('确定取消该预约吗？已支付金额将退回余额。', '取消预约', {
    type: 'warning',
    confirmButtonText: '确定取消',
    cancelButtonText: '再想想',
  }).then(async () => {
    await cancelBooking(item.id)
    ElMessage.success('已取消，费用已退回余额')
    await load()
  }).catch(() => {})
}

function onDelete(item) {
  ElMessageBox.confirm('删除后该记录将不再显示（历史数据保留供统计）。', '删除预约记录', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  }).then(async () => {
    await hideBooking(item.id)
    ElMessage.success('已删除')
    await load()
  }).catch(() => {})
}

/* ===== 评价(仅已完成,一单一评) ===== */
const reviewVisible = ref(false)
const reviewSubmitting = ref(false)
const reviewForm = reactive({ bookingId: null, score: 5, content: '' })

function openReview(item) {
  Object.assign(reviewForm, { bookingId: item.id, score: 5, content: '' })
  reviewVisible.value = true
}

async function submitReview() {
  reviewSubmitting.value = true
  try {
    await reviewBooking(reviewForm.bookingId, reviewForm.score, reviewForm.content || null)
    ElMessage.success('评价成功，感谢反馈')
    reviewVisible.value = false
    await load()
  } finally {
    reviewSubmitting.value = false
  }
}

function fmtTime(iso) {
  return iso ? iso.slice(5, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="bookings-page">
    <PageHeader
      dark
      title="我的预约"
      subtitle="预约单全生命周期：待支付 → 待确认 → 已确认 → 核销完成"
    >
      <el-button type="primary" plain @click="router.push('/resources')">
        <CalendarCheck :size="14" style="margin-right: 5px" />去约课
      </el-button>
    </PageHeader>

    <!-- 状态页签 -->
    <div class="status-tabs">
      <button
        v-for="t in statusTabs"
        :key="t.value"
        class="status-tab"
        :class="{ active: activeStatus === t.value }"
        type="button"
        @click="setTab(t.value)"
      >
        {{ t.label }}
      </button>
    </div>

    <div v-loading="loading" class="booking-list">
      <div v-if="!list.length && !loading" class="empty">
        暂无预约，去<a @click="router.push('/resources')" class="link">课程与场地</a>挑一节吧
      </div>

      <div v-for="b in list" :key="b.id" class="booking-card">
        <div class="bk-main">
          <div class="bk-head">
            <b class="bk-name">{{ b.resourceName }}<span v-if="b.courtNo" class="bk-court">{{ b.courtNo }}号场</span></b>
            <el-tag :type="statusTag[b.status]" effect="dark" size="small" round>{{ statusText[b.status] }}</el-tag>
          </div>
          <div class="bk-meta">
            <span><CalendarCheck :size="13" />{{ fmtTime(b.startTime) }} - {{ fmtTime(b.endTime).slice(6) }}</span>
            <span v-if="b.coachName">教练 {{ b.coachName }}</span>
            <span class="bk-type">{{ typeText[b.resourceType] }}</span>
          </div>
          <div class="bk-price">
            基准价 ￥{{ Number(b.basePrice).toFixed(2) }} × 折扣 {{ Number(b.discount) }} =
            <b>￥{{ Number(b.payAmount).toFixed(2) }}</b>
          </div>
          <div v-if="b.cancelReason" class="bk-reason">原因：{{ b.cancelReason }}</div>
        </div>

        <!-- 已确认:签到码(教练课)+取消入口;场地类为包场,直接入场 -->
        <div v-if="b.status === 'CONFIRMED' || b.status === 'COMPLETED'" class="bk-checkin-group">
          <div v-if="b.checkinCode" class="bk-checkin">
            <QrCode :size="16" />
            <span class="code">{{ b.checkinCode }}</span>
            <span class="hint">到店出示</span>
          </div>
          <div v-else class="bk-checkin">
            <MapPin :size="16" />
            <span class="hint">包场时段，直接入场即可</span>
          </div>
          <el-button v-if="b.status === 'CONFIRMED'" size="small" plain type="danger" @click="onCancel(b)">取消</el-button>
          <template v-if="b.status === 'COMPLETED'">
            <!-- 已评:回显星级;未评:评价按钮 -->
            <span v-if="b.reviewScore" class="given-stars">
              <Star v-for="i in 5" :key="i" :size="13" :stroke-width="2" :class="{ on: i <= b.reviewScore }" />
            </span>
            <el-button v-else-if="b.resourceType !== 'venue'" size="small" plain type="warning" @click="openReview(b)">
              <Star :size="12" style="margin-right: 3px" />评价
            </el-button>
          </template>
          <el-button v-if="b.status === 'COMPLETED'" size="small" text type="info" @click="onDelete(b)">删除</el-button>
        </div>

        <!-- 待支付:倒计时+支付/取消 -->
        <div v-else-if="b.status === 'PENDING_PAY'" class="bk-actions">
          <div class="countdown">
            <Clock3 :size="13" />
            <span class="tnum">{{ payCountdown(b.id) }}</span> 后超时
          </div>
          <el-button type="primary" size="small" @click="onPay(b)">余额支付</el-button>
          <el-button size="small" plain @click="onCancel(b)">取消</el-button>
        </div>

        <!-- 待确认:可取消 -->
        <div v-else-if="b.status === 'PENDING_AUDIT'" class="bk-actions">
          <el-button size="small" plain type="danger" @click="onCancel(b)">取消预约</el-button>
        </div>

        <!-- 终态(已取消/已驳回/已完成/爽约):可删除记录 -->
        <div v-else class="bk-actions">
          <el-button size="small" text type="info" @click="onDelete(b)">删除记录</el-button>
        </div>
      </div>
    </div>
    <!-- 评价弹窗 -->
    <el-dialog v-model="reviewVisible" title="评价本次课程" width="400px">
      <div class="star-row">
        <el-rate v-model="reviewForm.score" :texts="['很差', '较差', '一般', '满意', '超棒']" show-text />
      </div>
      <el-input
        v-model="reviewForm.content"
        type="textarea"
        :rows="3"
        maxlength="500"
        show-word-limit
        placeholder="说说这节课的体验（可选）"
        style="margin-top: 14px"
      />
      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button type="primary" :loading="reviewSubmitting" @click="submitReview">提交评价</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.bookings-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.status-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.status-tab {
  padding: 6px 16px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.status-tab.active {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}

.booking-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 120px;
}

.booking-card {
  display: flex;
  align-items: center;
  gap: 18px;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 15px 18px;
}

.bk-main {
  flex: 1;
  min-width: 0;
}
.bk-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}
.bk-court {
  margin-left: 6px;
  font-size: 11px;
  color: #ff8f6f;
  font-weight: 600;
}
.bk-name {
  font-size: 15px;
  color: #e8eaee;
}
.bk-meta {
  display: flex;
  gap: 16px;
  font-size: 12.5px;
  color: #7a8494;
  margin-bottom: 6px;
}
.bk-meta span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.bk-type {
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 999px;
  padding: 0 8px;
}
.bk-price {
  font-size: 12.5px;
  color: #667080;
}
.bk-price b {
  color: #ffb86b;
  font-size: 14px;
}
.bk-reason {
  margin-top: 4px;
  font-size: 12px;
  color: #ff8fa8;
}

.bk-checkin-group {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.bk-checkin {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 8px 18px;
  border-radius: 10px;
  background: rgba(255, 91, 46, 0.1);
  border: 1px dashed rgba(255, 91, 46, 0.4);
  color: #ff8f6f;
}
.bk-checkin .code {
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 3px;
  font-variant-numeric: tabular-nums;
}
.bk-checkin .hint {
  font-size: 10.5px;
  color: #8a92a0;
}

.given-stars {
  display: inline-flex;
  gap: 2px;
  color: #3a414d;
  padding: 0 4px;
}
.given-stars .on {
  color: #ffb86b;
}

.bk-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}
.countdown {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  color: #ffc07a;
}
.countdown .tnum {
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.empty {
  text-align: center;
  color: #667080;
  padding: 48px 0;
  font-size: 13.5px;
}
.link {
  color: #ff8f6f;
  cursor: pointer;
}
</style>
