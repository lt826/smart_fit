<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CalendarCheck, Dumbbell, MapPin, Search, Users } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { createBooking, getCourtMap } from '@/api/booking'
import { cancelWaitlist, getMyWaitlist, joinWaitlist } from '@/api/waitlist'
import { getRecommendations } from '@/api/recommend'
import { getGroupWeek, getResourceSlots, getResources } from '@/api/resource'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
const isMember = computed(() => userStore.userInfo?.role === 'member')

const typeOptions = [
  { value: '', label: '全部' },
  { value: 'group', label: '团课' },
  { value: 'pt', label: '私教' },
  { value: 'venue', label: '场地' },
]
const typeText = { group: '团课', pt: '私教', venue: '场地' }
const statusText = { 1: '开放中', 2: '维护中', 0: '已下架' }
const statusTag = { 1: 'success', 2: 'warning', 0: 'info' }
const slotStatusText = { 0: '可预约', 1: '已满员', 2: '已取消', 3: '已结束' }
const slotStatusTag = { 0: 'success', 1: 'warning', 2: 'info', 3: 'info' }
const weekdayText = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

const loading = ref(false)
const resources = ref([])
const total = ref(0)
const query = ref({ page: 1, size: 12, type: '', keyword: '' })

const selected = ref(null)

/* ===== 未来7天日期条 ===== */
const days = computed(() => {
  const out = []
  for (let i = 0; i < 7; i++) {
    const d = new Date()
    d.setDate(d.getDate() + i)
    out.push({
      value: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`,
      label: i === 0 ? '今天' : i === 1 ? '明天' : `${d.getMonth() + 1}/${d.getDate()}`,
      weekday: weekdayText[d.getDay()],
    })
  }
  return out
})
const activeDay = ref(days.value[0].value)

/* ===== 场次 ===== */
const slotsLoading = ref(false)
const slots = ref([])

async function loadResources() {
  loading.value = true
  try {
    const data = await getResources({
      page: query.value.page,
      size: query.value.size,
      type: query.value.type || undefined,
      keyword: query.value.keyword || undefined,
    })
    resources.value = data.records
    total.value = data.total
    // 保持选中项仍在列表中,否则清空场次面板
    if (selected.value && !resources.value.some(r => r.id === selected.value.id)) {
      selected.value = null
      slots.value = []
    }
  } finally {
    loading.value = false
  }
}

function setType(v) {
  query.value.type = v
  query.value.page = 1
  loadResources()
}

function search() {
  query.value.page = 1
  loadResources()
}

async function selectResource(r) {
  if (r.type === 'group') {
    // 团课:统一日历模式,跳到该课最近的日期并高亮
    jumpResource(r)
    return
  }
  jump.value = null
  panelMode.value = 'single'
  selected.value = r
  slotsLoading.value = true
  try {
    slots.value = await getResourceSlots(r.id)
  } finally {
    slotsLoading.value = false
  }
}

const daySlots = computed(() => {
  if (panelMode.value === 'all') {
    return weekSlots.value
      .filter(s => s.date === activeDay.value)
      .map(s => ({
        id: s.slotId, resourceId: s.resourceId, resourceName: s.resourceName,
        coachName: s.coachName, startTime: s.startTime, endTime: s.endTime,
        remaining: s.remaining, capacity: s.capacity, basePrice: s.basePrice, status: 0,
      }))
  }
  return slots.value.filter(s => s.startTime.startsWith(activeDay.value))
})

function timeRange(s) {
  return `${s.startTime.slice(11, 16)} - ${s.endTime.slice(11, 16)}`
}

function dateText(iso) {
  const d = new Date(iso)
  return `${d.getMonth() + 1}月${d.getDate()}日 ${weekdayText[d.getDay()]}`
}

const booking = ref(false)

/* ===== 统一团课日历 =====
   面板两种模式:all=每天展示全部团课(默认);single=单个资源(场地/私教)的场次
   点击团课资源卡 → 跳到该课最近的日期并高亮,箭头循环多个日期 */
const weekSlots = ref([])
const panelMode = ref('all')
/* 跳转态 {resourceId, name, days:[日期...], idx} */
const jump = ref(null)
const flashIds = ref(new Set())
let flashTimer = null

async function loadWeekBoard() {
  try {
    weekSlots.value = await getGroupWeek()
  } catch { weekSlots.value = [] }
}

function weekCount(resourceId) {
  return weekSlots.value.filter(s => s.resourceId === resourceId).length
}

function dayCount(date) {
  return weekSlots.value.filter(s => s.date === date).length
}

/** 点击团课资源卡:日历跳到最近一次开课日期并高亮该课场次行 */
function jumpResource(r) {
  const mine = weekSlots.value.filter(s => s.resourceId === r.id)
  if (!mine.length) {
    panelMode.value = 'single'
    selected.value = r
    ElMessage.info('该课程本周暂无排期')
    return
  }
  selected.value = r
  panelMode.value = 'all'
  const days = [...new Set(mine.map(s => s.date))]
  jump.value = { resourceId: r.id, name: r.name, days, idx: 0 }
  applyJumpDay()
}

/** 应用当前idx:切日期+高亮该课当天场次行+滚动到日历 */
function applyJumpDay() {
  const j = jump.value
  if (!j) return
  activeDay.value = j.days[j.idx]
  const dayRows = weekSlots.value.filter(s => s.resourceId === j.resourceId && s.date === activeDay.value)
  flashIds.value = new Set(dayRows.map(s => s.slotId))
  clearTimeout(flashTimer)
  flashTimer = setTimeout(() => { flashIds.value = new Set() }, 2200)
  document.querySelector('.slot-panel')?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
}

function jumpStep(delta) {
  const j = jump.value
  if (!j) return
  j.idx = (j.idx + delta + j.days.length) % j.days.length
  applyJumpDay()
}

/* ===== 猜你喜欢(协同过滤) ===== */
const recItems = ref([])

async function loadRecommend() {
  try {
    recItems.value = (await getRecommendations(8)).items || []
  } catch { recItems.value = [] }
}

/** 点击推荐卡:团课定位日历,场地/私教打开单资源面板 */
function onRecClick(r) {
  const resource = resources.value.find(x => x.id === r.resourceId)
  if (resource) selectResource(resource)
  else router.push(`/resources?focus=${r.resourceId}`)
}

const recTypeText = { group: '团课', pt: '私教', venue: '场地' }

/* ===== 候补(满员场次) ===== */
const myWaitSlots = ref(new Set())
const waiting = ref(0)

const myBookedSlots = ref(new Set())

async function loadMyWaitlist() {
  if (!isMember.value) return
  try {
    const data = await getMyWaitlist()
    myWaitSlots.value = new Set(data.waiting || [])
    myBookedSlots.value = new Set(data.booked || [])
  } catch {
    myWaitSlots.value = new Set()
    myBookedSlots.value = new Set()
  }
}

async function onWaitlist(s) {
  if (myWaitSlots.value.has(s.id)) {
    waiting.value = s.id
    try {
      await cancelWaitlist(s.id)
      myWaitSlots.value.delete(s.id)
      myWaitSlots.value = new Set(myWaitSlots.value)
      ElMessage.success('已取消候补')
    } finally { waiting.value = 0 }
  } else {
    waiting.value = s.id
    try {
      await joinWaitlist(s.id)
      myWaitSlots.value.add(s.id)
      myWaitSlots.value = new Set(myWaitSlots.value)
      ElMessage.success('已加入候补，有空位释放时会消息提醒您')
    } finally { waiting.value = 0 }
  }
}

/* ===== 场地号选择(venue类预约) ===== */
const courtDialog = ref(false)
const courtLoading = ref(false)
const courtMap = ref({ capacity: 0, taken: [] })
const pickedCourt = ref(null)
const pendingSlot = ref(null)

const courtList = computed(() => {
  const taken = new Set(courtMap.value.taken || [])
  const out = []
  for (let i = 1; i <= courtMap.value.capacity; i++) out.push({ no: i, taken: taken.has(i) })
  return out
})

async function onBook(slot) {
  if (!localStorage.getItem('smartfit_token')) {
    ElMessage.warning('请先登录后再预约')
    router.push('/login')
    return
  }
  if (!isMember.value) {
    ElMessage.info('仅会员账号可预约，您当前是教练/管理员身份')
    return
  }
  // 场地类:先选场地号再下单
  if (selected.value.type === 'venue') {
    pendingSlot.value = slot
    pickedCourt.value = null
    courtDialog.value = true
    courtLoading.value = true
    try {
      courtMap.value = await getCourtMap(slot.id)
    } catch (e) {
      courtDialog.value = false
    } finally {
      courtLoading.value = false
    }
    return
  }
  doBook(slot)
}

async function doBook(slot, courtNo) {
  try {
    await ElMessageBox.confirm(
      `${selected.value.name}${courtNo ? ' ' + courtNo + '号场' : ''} ${slot.startTime.slice(5, 16).replace('T', ' ')}，实付 ￥${Number(slot.basePrice).toFixed(2)}（按等级折扣计价）`,
      '确认预约',
      { confirmButtonText: '确认预约', cancelButtonText: '再想想', type: 'info' },
    )
  } catch {
    return
  }
  booking.value = true
  try {
    const vo = await createBooking(slot.id, courtNo)
    if (vo.status === 'PENDING_PAY') {
      ElMessage.warning('余额不足，订单已挂起，请在15分钟内到「我的预约」完成支付')
    } else {
      ElMessage.success(vo.status === 'CONFIRMED' ? '预约成功，直接生效' : '预约成功，等待教练确认')
    }
    courtDialog.value = false
    // 刷新场次面板的名额
    slots.value = await getResourceSlots(selected.value.id)
  } finally {
    booking.value = false
  }
}

onMounted(async () => {
  await loadResources()
  loadWeekBoard()
  loadMyWaitlist()
  loadRecommend()
  // 从工作台推荐卡跳入:聚焦对应资源
  const focus = route.query.focus
  if (focus) {
    const r = resources.value.find(x => x.id === Number(focus))
    if (r) {
      selectResource(r)
      document.querySelector('.res-grid')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    }
  }
})
</script>

<template>
  <div class="browse-page">
    <PageHeader
      dark
      title="课程与场地"
      subtitle="选择感兴趣的资源，查看未来 7 天的可约场次"
    />

    <!-- 筛选栏 -->
    <div class="filter-bar">
      <div class="type-tabs">
        <button
          v-for="t in typeOptions"
          :key="t.value"
          class="type-tab"
          :class="{ active: query.type === t.value }"
          type="button"
          @click="setType(t.value)"
        >
          {{ t.label }}
        </button>
      </div>
      <div class="search-box">
        <el-input
          v-model="query.keyword"
          placeholder="搜索资源名称"
          :prefix-icon="Search"
          clearable
          @keyup.enter="search"
        />
        <el-button type="primary" @click="search">搜索</el-button>
      </div>
    </div>

    <!-- 资源卡片 -->
    <div v-loading="loading" class="res-grid">
      <button
        v-for="r in resources"
        :key="r.id"
        class="res-card"
        :class="{ selected: selected?.id === r.id }"
        type="button"
        @click="selectResource(r)"
      >
        <!-- 封面铺满卡片作背景 -->
        <img v-if="r.imageUrl" :src="r.imageUrl" class="card-bg-img" alt="" />
        <div v-else class="card-bg-fallback"><Dumbbell :size="30" :stroke-width="1.6" /></div>
        <span class="card-scrim" />
        <el-tag class="res-type" :type="r.type === 'group' ? 'danger' : r.type === 'pt' ? 'warning' : 'info'" effect="dark" size="small" round>
          {{ typeText[r.type] }}
        </el-tag>
        <el-tag v-if="r.minLevel === 1" class="res-vip" effect="dark" size="small" round>VIP</el-tag>
        <div class="res-body">
          <div class="res-name-line">
            <b class="res-name">{{ r.name }}</b>
            <el-tag :type="statusTag[r.status]" effect="plain" size="small">{{ statusText[r.status] }}</el-tag>
          </div>
          <p class="res-desc">{{ r.description || '暂无介绍' }}</p>
          <div class="res-foot">
            <span class="res-loc"><MapPin :size="13" :stroke-width="2" />{{ r.location || '待定' }}</span>
            <span class="res-pick">查看场次<CalendarCheck :size="13" :stroke-width="2" /></span>
          </div>
        </div>
      </button>
      <div v-if="!loading && !resources.length" class="empty">没有符合条件的资源</div>
    </div>

    <!-- 分页 -->
    <div v-if="total > query.size" class="res-pagination">
      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.size"
        :total="total"
        layout="prev, pager, next, total"
        background
        @current-change="loadResources"
      />
    </div>

    <!-- 猜你喜欢 -->
    <div v-if="recItems.length" class="rec-row">
      <span class="rec-label">猜你喜欢</span>
      <div class="rec-scroll">
        <button
          v-for="r in recItems"
          :key="r.resourceId"
          class="rec-chip"
          type="button"
          :style="r.imageUrl ? { backgroundImage: `url(${r.imageUrl})` } : {}"
          @click="onRecClick(r)"
        >
          <span class="rc-type">{{ recTypeText[r.type] }}</span>
          <b class="rc-name">{{ r.name }}</b>
        </button>
      </div>
    </div>

    <!-- 团课日历 / 单资源场次面板 -->
    <div v-if="panelMode === 'all' ? weekSlots.length : selected" class="slot-panel">
      <div class="slot-head">
        <h3 class="slot-title">
          {{ panelMode === 'all' ? '团课日历' : selected.name + ' · 未来 7 天场次' }}
        </h3>
        <div v-if="jump" class="jump-bar">
          <span class="jump-name">{{ jump.name }}</span>
          <button type="button" @click="jumpStep(-1)">‹</button>
          <span>{{ jump.idx + 1 }} / {{ jump.days.length }}</span>
          <button type="button" @click="jumpStep(1)">›</button>
        </div>
        <span v-else class="slot-hint">点击日期切换；点击上方团课卡片可定位到该课</span>
      </div>
      <div class="day-tabs">
        <button
          v-for="d in days"
          :key="d.value"
          class="day-tab"
          :class="{ active: activeDay === d.value }"
          type="button"
          @click="jump = null; activeDay = d.value"
        >
          <b>{{ d.label }}</b>
          <span v-if="panelMode === 'all' && dayCount(d.value)" class="day-count">{{ dayCount(d.value) }}场</span>
          <span v-else>{{ d.weekday }}</span>
        </button>
      </div>

      <div v-loading="slotsLoading" class="slot-list">
        <div v-if="!daySlots.length && !slotsLoading" class="slot-empty">
          该日期暂无{{ panelMode === 'all' ? '团课' : '排期' }}，看看其他日子吧
        </div>
        <div
          v-for="s in daySlots"
          :key="s.id"
          class="slot-row"
          :class="{ flash: flashIds.has(s.id), target: jump && s.resourceId === jump.resourceId }"
        >
          <div class="slot-time">
            <b>{{ timeRange(s) }}</b>
            <span>{{ dateText(s.startTime) }}</span>
          </div>
          <div v-if="panelMode === 'all'" class="slot-course">
            <b>{{ s.resourceName }}</b>
            <span>{{ s.coachName || '待定教练' }}</span>
          </div>
          <div class="slot-cap">
            <div class="cap-bar"><i :style="{ width: Math.round((s.capacity - (s.remaining ?? 0)) / s.capacity * 100) + '%' }" /></div>
            <span><Users :size="12" :stroke-width="2" />{{ s.capacity - (s.remaining ?? 0) }}/{{ s.capacity }}</span>
          </div>
          <span class="slot-price">￥{{ Number(s.basePrice).toFixed(0) }}</span>
          <el-tag v-if="myBookedSlots.has(s.id)" type="success" effect="dark" size="small" round>已预约</el-tag>
          <template v-else-if="s.remaining === 0">
            <button v-if="isMember" class="wait-btn" :class="{ joined: myWaitSlots.has(s.id) }" type="button" :disabled="waiting === s.id" @click="onWaitlist(s)">
              {{ myWaitSlots.has(s.id) ? '取消候补' : '候补' }}
            </button>
            <el-tag v-else type="info" effect="dark" size="small" round>已满员</el-tag>
          </template>
          <button v-else-if="isMember" class="book-btn" :class="{ loading: booking }" type="button" @click="onBook(s)">预 约</button>
          <span v-else class="non-member-hint">会员可约</span>
        </div>
      </div>
    </div>

    <!-- 场地号选择弹窗 -->
    <el-dialog v-model="courtDialog" title="选择场地号" width="420px" align-center>
      <div v-loading="courtLoading" class="court-box">
        <p class="court-tip">
          {{ selected?.name }} · {{ pendingSlot ? pendingSlot.startTime.slice(5, 16).replace('T', ' ') : '' }}
          <br />灰色为已被占用的场地号
        </p>
        <div class="court-grid">
          <button
            v-for="c in courtList"
            :key="c.no"
            class="court-item"
            :class="{ taken: c.taken, picked: pickedCourt === c.no }"
            type="button"
            :disabled="c.taken"
            @click="pickedCourt = c.no"
          >
            {{ c.no }}号场
            <span>{{ c.taken ? '已占' : '可约' }}</span>
          </button>
        </div>
      </div>
      <template #footer>
        <el-button @click="courtDialog = false">取 消</el-button>
        <el-button type="primary" :disabled="!pickedCourt" :loading="booking" @click="doBook(pendingSlot, pickedCourt)">
          预约 {{ pickedCourt ? pickedCourt + '号场' : '' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 深色驾驶舱风内容页,与工作台一致 */
.browse-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

/* ===== 筛选栏 ===== */
.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.type-tabs {
  display: flex;
  gap: 8px;
}
.type-tab {
  padding: 7px 18px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.type-tab:hover {
  color: #fff;
}
.type-tab.active {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}
.search-box {
  display: flex;
  gap: 8px;
  width: 320px;
}
.search-box :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
}

/* ===== 资源卡片 ===== */
.res-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  min-height: 120px;
}
.res-card {
  position: relative;
  text-align: left;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  overflow: hidden;
  cursor: pointer;
  padding: 0;
  transition: border-color 0.2s, transform 0.2s;
  font-family: inherit;
}
.res-card:hover {
  transform: translateY(-3px);
  border-color: rgba(255, 91, 46, 0.45);
}
.res-card.selected {
  border-color: var(--sf-accent);
  box-shadow: 0 0 0 1px var(--sf-accent);
}
/* 封面铺满整卡:降透明度+压暗渐变,文字浮在上层 */
.card-bg-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0.5;
  transition: opacity 0.25s, transform 0.25s;
}
.res-card:hover .card-bg-img {
  opacity: 0.62;
  transform: scale(1.04);
}
.card-bg-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: rgba(255, 143, 111, 0.75);
  background: linear-gradient(118deg, #1b1f27 0%, #241a14 100%);
}
.card-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(14, 16, 19, 0.18) 0%, rgba(14, 16, 19, 0.52) 46%, rgba(14, 16, 19, 0.93) 100%);
  pointer-events: none;
}
.res-type {
  position: absolute;
  top: 10px;
  left: 10px;
  z-index: 2;
}
.res-vip {
  position: absolute;
  top: 10px;
  right: 10px;
  z-index: 2;
}
.res-body {
  position: relative;
  z-index: 1;
  padding: 64px 15px 14px;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  gap: 8px;
  min-height: 172px;
  box-sizing: border-box;
}
.res-name-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.res-name {
  font-size: 15px;
  color: #f2f4f7;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.5);
}
.res-desc {
  margin: 0;
  font-size: 12.5px;
  color: #98a1af;
  line-height: 1.7;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.res-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #8a92a0;
}
.res-loc {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.res-pick {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #ff8f6f;
}
.res-pagination {
  display: flex;
  justify-content: center;
  margin-top: 18px;
}
.res-pagination :deep(.el-pagination) {
  --el-pagination-bg-color: #16191f;
  --el-pagination-text-color: #7a8494;
  --el-pagination-button-bg-color: #16191f;
  --el-pagination-hover-color: #ff8f6f;
}
.empty {
  grid-column: 1 / -1;
  text-align: center;
  color: #667080;
  padding: 40px 0;
}

/* 团课卡角标 */
.res-week {
  position: absolute;
  bottom: 10px;
  right: 10px;
  z-index: 2;
  font-size: 10.5px;
  font-weight: 600;
  color: #ffb86b;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgba(255, 184, 107, 0.4);
  border-radius: 999px;
  padding: 1px 8px;
}

/* 跳转指示(日历面板头) */
.jump-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #ff8f6f;
}
.jump-name {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}
.jump-bar button {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  border: 1px solid rgba(255, 91, 46, 0.45);
  background: rgba(255, 91, 46, 0.1);
  color: #ff8f6f;
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
}
.jump-bar button:hover {
  background: rgba(255, 91, 46, 0.22);
}

/* 日历行:课程名单元格 */
.slot-course {
  flex: 1;
  min-width: 130px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.slot-course b {
  font-size: 13.5px;
  color: #e8eaee;
}
.slot-course span {
  font-size: 11.5px;
  color: #667080;
}

/* 跳转定位的课程行:持续橙色左边条 */
.slot-row.target {
  box-shadow: inset 3px 0 0 var(--sf-accent);
  background: rgba(255, 91, 46, 0.05);
}

/* 场次行高亮闪烁 */
.slot-row.flash {
  animation: slotFlash 2.2s ease;
  border-radius: 8px;
}
@keyframes slotFlash {
  0% { background: rgba(255, 91, 46, 0.28); box-shadow: inset 3px 0 0 var(--sf-accent); }
  60% { background: rgba(255, 91, 46, 0.14); box-shadow: inset 3px 0 0 var(--sf-accent); }
  100% { background: transparent; }
}

/* 日期tab上的场次数 */
.day-tab .day-count {
  font-size: 11px;
  color: #ff8f6f;
}

/* ===== 场次面板 ===== */
.slot-panel {
  margin-top: 16px;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 18px 20px;
  min-height: 180px;
}
.slot-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.slot-title {
  font-size: 15px;
  font-weight: 700;
  color: #f2f4f7;
}
.slot-hint {
  font-size: 12px;
  color: #667080;
}
.day-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}
.day-tab {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  min-width: 64px;
  padding: 7px 10px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: rgba(255, 255, 255, 0.03);
  cursor: pointer;
  transition: all 0.15s;
  font-family: inherit;
}
.day-tab b {
  font-size: 13px;
  color: #aab2bf;
}
.day-tab span {
  font-size: 11px;
  color: #667080;
}
.day-tab.active {
  background: rgba(255, 91, 46, 0.14);
  border-color: var(--sf-accent);
}
.day-tab.active b,
.day-tab.active span {
  color: #ff8f6f;
}

.slot-list {
  min-height: 70px;
}
.slot-empty {
  text-align: center;
  color: #667080;
  font-size: 13px;
  padding: 22px 0;
}
.slot-row {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 11px 4px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.slot-row:last-child {
  border-bottom: none;
}
.slot-time {
  flex-shrink: 0;
  width: 120px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.slot-time b {
  font-size: 14px;
  color: #e8eaee;
  font-variant-numeric: tabular-nums;
}
.slot-time span {
  font-size: 11.5px;
  color: #667080;
}
.slot-cap {
  flex: 1;
  max-width: 220px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.cap-bar {
  flex: 1;
  height: 4px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.07);
  overflow: hidden;
}
.cap-bar i {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: linear-gradient(90deg, #a63c14, #ff5b2e, #ffb86b);
}
.slot-cap span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #8a92a0;
  font-variant-numeric: tabular-nums;
}
.slot-price {
  flex-shrink: 0;
  font-size: 16px;
  font-weight: 800;
  color: #ffb86b;
}
.book-btn {
  flex-shrink: 0;
  padding: 7px 22px;
  border-radius: 999px;
  border: none;
  background: var(--sf-accent);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 2px;
  cursor: pointer;
  transition: background 0.15s;
}
.book-btn:hover {
  background: var(--sf-accent-hover);
}

.non-member-hint {
  flex-shrink: 0;
  font-size: 12px;
  color: #565f6e;
  padding: 0 6px;
}

/* 候补按钮 */
.wait-btn {
  flex-shrink: 0;
  padding: 6px 16px;
  border-radius: 999px;
  border: 1px solid rgba(255, 184, 107, 0.5);
  background: rgba(255, 184, 107, 0.1);
  color: #ffb86b;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.15s;
  font-family: inherit;
}
.wait-btn:hover {
  background: rgba(255, 184, 107, 0.2);
}
.wait-btn.joined {
  border-color: rgba(255, 255, 255, 0.2);
  background: transparent;
  color: #8a92a0;
}
.wait-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* ===== 猜你喜欢 ===== */
.rec-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}
.rec-label {
  flex-shrink: 0;
  font-size: 13.5px;
  font-weight: 700;
  color: #f2f4f7;
}
.rec-scroll {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding-bottom: 4px;
  scrollbar-width: thin;
  scrollbar-color: #333a45 transparent;
}
.rec-chip {
  position: relative;
  flex-shrink: 0;
  width: 156px;
  height: 76px;
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background-size: cover;
  background-position: center;
  overflow: hidden;
  cursor: pointer;
  display: flex;
  align-items: flex-end;
  padding: 8px 10px;
  font-family: inherit;
  transition: transform 0.18s, border-color 0.18s, box-shadow 0.18s;
}
.rec-chip::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(14,16,19,0.05) 30%, rgba(14,16,19,0.9) 100%);
  transition: transform 0.25s;
}
.rec-chip:hover {
  transform: translateY(-3px);
  border-color: rgba(255, 91, 46, 0.55);
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.35);
}
.rec-chip:hover::before { transform: scale(1.05); }
.rc-type {
  position: absolute;
  top: 7px;
  left: 9px;
  z-index: 1;
  font-size: 10px;
  color: #ff8f6f;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgba(255, 143, 111, 0.3);
  border-radius: 999px;
  padding: 1px 8px;
}
.rc-name {
  position: relative;
  z-index: 1;
  font-size: 13px;
  font-weight: 600;
  color: #f2f4f7;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.55);
}

/* ===== 场地号选择弹窗 ===== */
:deep(.el-dialog) {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.08);
}
:deep(.el-dialog__title),
:deep(.el-dialog__footer .el-button) {
  color: #f2f4f7;
}
.court-box {
  min-height: 120px;
}
.court-tip {
  margin: 0 0 14px;
  font-size: 13px;
  color: #aab2bf;
  line-height: 1.7;
}
.court-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}
.court-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 10px 0;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.15s;
  font-family: inherit;
}
.court-item span {
  font-size: 11px;
  font-weight: 500;
  color: #ff8f6f;
}
.court-item:not(.taken):hover {
  border-color: var(--sf-accent);
  background: rgba(255, 91, 46, 0.1);
}
.court-item.picked {
  background: rgba(255, 91, 46, 0.16);
  border-color: var(--sf-accent);
  box-shadow: 0 0 0 1px var(--sf-accent);
}
.court-item.picked span {
  color: #ff8f6f;
}
.court-item.taken {
  opacity: 0.32;
  cursor: not-allowed;
  filter: grayscale(1);
  border-color: rgba(255, 255, 255, 0.1);
}
.court-item.taken span {
  color: #7a8494;
}

@media (max-width: 1100px) {
  .res-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
