<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowRight,
  CalendarCheck,
  Crown,
  CalendarRange,
  ClipboardList,
  Clock,
  Dumbbell,
  Flame,
  Medal,
  MoveRight,
  ScanLine,
  ShieldCheck,
  Star,
  Target,
  TrendingDown,
  TrendingUp,
  Trophy,
  Users,
  Wallet,
} from 'lucide-vue-next'
import BaseChart from '@/components/BaseChart.vue'
import PulseLine from '@/components/PulseLine.vue'
import { useUserStore } from '@/stores/user'
import { getCoachRank, getHourlyHeat, getMyStats, getResourceRank, getTodaySessions, getTrend } from '@/api/stats'
import { getNotifications } from '@/api/notification'
import { getGroupWeek } from '@/api/resource'
import { getRecommendations } from '@/api/recommend'

const router = useRouter()
const userStore = useUserStore()
const user = computed(() => userStore.userInfo)
const role = computed(() => user.value?.role || 'member')

const roleText = { admin: '运营中心', coach: '教练工作台', member: '训练中心' }
const sloganMap = {
  admin: '让每一次资源调度都有数据支撑',
  coach: '每一节课，都值得被认真对待',
  member: '每一次训练，都算数',
}

const greetingText = computed(() => {
  const h = new Date().getHours()
  if (h < 11) return '上午好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})
const todayText = new Date().toLocaleDateString('zh-CN', {
  year: 'numeric',
  month: 'long',
  day: 'numeric',
  weekday: 'long',
})

/* ===================== 真实统计(接口拉取,失败回退0) ===================== */
const myStats = ref({})
const trendData = ref([])

onMounted(async () => {
  getMyStats()
    .then(d => (myStats.value = d))
    .catch(() => {})
  getTrend(14)
    .then(d => (trendData.value = d))
    .catch(() => {})
})

const heroMeters = computed(() => {
  const s = myStats.value
  if (role.value === 'coach') {
    return [
      { label: '未来场次', value: `${s.futureSlots ?? 0} 场` },
      { label: '累计带课', value: `${s.taughtCount ?? 0} 人次` },
      { label: '综合评分', value: s.avgScore != null ? `${s.avgScore} 分` : '暂无' },
    ]
  }
  if (role.value === 'admin') {
    return [
      { label: '今日预约', value: `${s.todayBookings ?? 0} 单` },
      { label: '在册会员', value: `${s.totalMembers ?? 0} 人` },
      { label: '本月营收', value: `￥${Number(s.monthRevenue ?? 0).toFixed(0)}` },
    ]
  }
  return [
    { label: '累计训练', value: `${s.completedCount ?? 0} 次` },
    { label: '进行中预约', value: `${s.activeCount ?? 0} 单` },
    { label: '出勤率', value: `${s.attendanceRate ?? 100}%` },
  ]
})

const kpis = computed(() => {
  const s = myStats.value
  if (role.value === 'coach') {
    return [
      { label: '未来场次', value: String(s.futureSlots ?? 0), unit: '场', icon: CalendarRange, accent: 'orange' },
      { label: '累计排班', value: String(s.totalSlots ?? 0), unit: '场', icon: ClipboardList, accent: 'blue' },
      { label: '带课人次', value: String(s.taughtCount ?? 0), unit: '人次', icon: Users, accent: 'teal' },
      { label: '学员好评率', value: '—', percent: null, icon: Star, accent: 'amber' },
    ]
  }
  if (role.value === 'admin') {
    return [
      { label: '今日预约单', value: String(s.todayBookings ?? 0), unit: '单', icon: CalendarCheck, accent: 'orange' },
      { label: '在册会员', value: String(s.totalMembers ?? 0), unit: '人', icon: Users, accent: 'blue' },
      { label: '本月营收', value: Number(s.monthRevenue ?? 0).toFixed(0), unit: '元', icon: Wallet, accent: 'amber' },
      { label: '核销率', percent: s.checkinRate ?? 0, icon: ScanLine, accent: 'orange' },
      { label: '爽约率', percent: s.noshowRate ?? 0, icon: TrendingDown, accent: 'teal' },
      { label: '场馆利用率', percent: s.utilization ?? 0, icon: Target, accent: 'blue' },
    ]
  }
  return [
    { label: '账户余额', value: Number(s.balance ?? user.value?.balance ?? 0).toFixed(2), unit: '元', icon: Wallet, accent: 'orange' },
    { label: '信用分', value: String(s.creditScore ?? user.value?.creditScore ?? '-'), unit: '分', icon: ShieldCheck, accent: 'teal' },
    { label: '累计训练', value: String(s.completedCount ?? 0), unit: '次', icon: Flame, accent: 'amber' },
    { label: '出勤率', percent: s.attendanceRate ?? 100, icon: CalendarCheck, accent: 'blue' },
    { label: '爽约次数', value: String(s.noshowCount ?? 0), unit: '次', icon: TrendingDown, accent: 'teal' },
    { label: '进行中预约', value: String(s.activeCount ?? 0), unit: '单', icon: Medal, accent: 'orange' },
  ]
})

/* ===================== 趋势图(真实) ===================== */
const trendTitle = computed(
  () => ({ admin: '近14天预约与核销趋势', coach: '近14天预约与核销趋势', member: '近14天预约与核销趋势' }[role.value]),
)

const AXIS = {
  axisTick: { show: false },
  axisLine: { lineStyle: { color: 'rgba(255,255,255,0.12)' } },
  axisLabel: { color: '#7a8494' },
}
const SPLIT = { splitLine: { lineStyle: { color: 'rgba(255,255,255,0.05)' } } }

const trendOption = computed(() => ({
  grid: { top: 36, left: 8, right: 16, bottom: 8, containLabel: true },
  tooltip: {
    trigger: 'axis',
    backgroundColor: '#1d2129',
    borderColor: 'rgba(255,255,255,0.1)',
    textStyle: { color: '#d6dae1' },
  },
  legend: { top: 4, right: 8, textStyle: { color: '#8a92a0' }, icon: 'roundRect', itemWidth: 12, itemHeight: 4 },
  xAxis: { type: 'category', boundaryGap: false, data: trendData.value.map(d => d.date), ...AXIS },
  yAxis: { type: 'value', ...SPLIT, axisLabel: { color: '#7a8494' }, minInterval: 1 },
  series: [
    {
      name: '预约量',
      type: 'line',
      smooth: true,
      symbol: 'circle',
      symbolSize: 5,
      showSymbol: false,
      data: trendData.value.map(d => d.bookings),
      lineStyle: { width: 2.5, color: '#ff5b2e' },
      itemStyle: { color: '#ff5b2e' },
      areaStyle: {
        color: {
          type: 'linear', x: 0, y: 0, x2: 0, y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(255, 91, 46, 0.3)' },
            { offset: 1, color: 'rgba(255, 91, 46, 0.02)' },
          ],
        },
      },
    },
    {
      name: '核销量',
      type: 'line',
      smooth: true,
      symbol: 'circle',
      symbolSize: 5,
      showSymbol: false,
      data: trendData.value.map(d => d.completed),
      lineStyle: { width: 2, color: '#3ec8b0' },
      itemStyle: { color: '#3ec8b0' },
    },
  ],
}))

/* ===================== 实时动态流(最近真实操作日志,轮换展示) ===================== */
const feed = ref([])
let feedTimer = null

onMounted(async () => {
  // 用最近的操作日志当动态流(管理员看全部,其他角色看通知)
  try {
    const items = await getNotifications({ size: 7 })
    feed.value = (items.records || []).map(n => ({
      id: n.id,
      tag: ({ AUDIT: '审核', REMIND: '提醒', CREDIT: '信用', SUSPEND: '停课', SYSTEM: '系统' })[n.type] || '系统',
      type: ({ AUDIT: 'primary', REMIND: 'info', CREDIT: 'success', SUSPEND: 'warning', SYSTEM: 'info' })[n.type] || 'info',
      text: `${n.title}：${(n.content || '').slice(0, 30)}`,
      time: n.createdAt ? n.createdAt.slice(5, 16).replace('T', ' ') : '',
    }))
  } catch {
    feed.value = []
  }
})
onBeforeUnmount(() => clearInterval(feedTimer))

/* 快捷入口按角色 */
const quickActions = computed(() => {
  if (role.value === 'admin') {
    return [
      { label: '资源管理', icon: Dumbbell, path: '/admin/resources' },
      { label: '预约审核', icon: ClipboardList, path: '/admin/audits' },
    ]
  }
  if (role.value === 'coach') {
    return [
      { label: '我的排班', icon: CalendarRange, path: '/coach/schedule' },
      { label: '签到核销', icon: ScanLine, path: '/coach/checkin' },
    ]
  }
  return [
    { label: '课程与场地', icon: Dumbbell, path: '/resources' },
    { label: '我的预约', icon: CalendarCheck, path: '/bookings' },
  ]
})

const bizLoop = ['资源发布', '时段查询', '预约申请', '冲突校验', '审核确认', '服务核销', '评价统计']

const statusTag = { 进行中: 'success', 即将开始: 'warning', 已结束: 'info' }
const typeTag = { 团课: 'danger', 私教: 'warning', 场地: 'info', group: 'danger', pt: 'warning', venue: 'info' }
const typeText = { group: '团课', pt: '私教', venue: '场地' }

/* ===== 教练评分榜/热度榜(所有角色可见,真实数据) ===== */
const coachRank = ref([])
const courseRank = ref([])
const sessions = ref([])
const heatData = ref([])
const heatDays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const heatSlots = ['08-10', '10-12', '12-14', '14-16', '16-18', '18-20', '20-22']

const loadDashboards = async () => {
  try {
    const [ranks, resources, heat] = await Promise.all([
      getCoachRank(),
      getResourceRank(),
      getHourlyHeat(),
    ])
    const maxScore = Math.max(...ranks.map(r => Number(r.avgScore) || 0), 1)
    coachRank.value = ranks.map(r => ({
      name: r.name, tag: r.tier === 1 ? '金牌' : null, score: r.avgScore || '暂无',
      sessions: r.sessions, pct: Math.round(((Number(r.avgScore) || 0) / maxScore) * 100),
    }))
    const maxCount = Math.max(...resources.map(r => r.count), 1)
    courseRank.value = resources.slice(0, 6).map(r => ({
      name: r.name, type: r.type, count: r.count, pct: Math.round((r.count / maxCount) * 100),
    }))
    // 时段热度映射到热力图(周维度用同一列铺开:仅展示时段分布)
    const maxHeat = Math.max(...heat.map(h => h.count), 1)
    heatData.value = heat.flatMap((h, hi) =>
      heatDays.map((_, d) => [d, hi, Math.round((h.count / maxHeat) * 100)]))
  } catch (err) { console.warn('[工作台] 榜单加载失败', err) }
}

/* ===================== 为你推荐(会员,协同过滤) ===================== */
const recItems = ref([])
const recFallback = ref('hot')

async function loadRecommend() {
  if (role.value !== 'member') return
  try {
    const data = await getRecommendations(6)
    recItems.value = data.items || []
    recFallback.value = data.fallback || 'hot'
  } catch { recItems.value = [] }
}

function recTypeText(t) {
  return ({ group: '团课', pt: '私教', venue: '场地' })[t] || t
}

/* ===================== 团课日历(趋势图下方) ===================== */
const calSlots = ref([])
const calDay = ref('')

const calDays = computed(() => {
  const out = []
  for (let i = 0; i < 7; i++) {
    const d = new Date()
    d.setDate(d.getDate() + i)
    const value = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    out.push({
      value,
      label: i === 0 ? '今天' : i === 1 ? '明天' : `${d.getMonth() + 1}/${d.getDate()}`,
      count: calSlots.value.filter(s => s.date === value).length,
    })
  }
  return out
})
const calRows = computed(() =>
  calSlots.value.filter(s => s.date === calDay.value)
    .sort((a, b) => String(a.startTime).localeCompare(String(b.startTime))))

async function loadCalendar() {
  try {
    calSlots.value = await getGroupWeek()
    if (!calDay.value) calDay.value = calDays.value[0].value
  } catch { calSlots.value = [] }
}

function calTime(s) {
  return String(s.startTime).slice(11, 16)
}

// 今日场次:后端聚合全部资源的今日场次(曾因未import资源API被静默吞错,改为单一后端接口)
const loadTodaySessions = async () => {
  try {
    const rows = await getTodaySessions(8)
    const now = new Date()
    sessions.value = rows
      .map(s => {
        const st = String(s.startTime), et = String(s.endTime)
        return {
          time: `${st.slice(11, 16)} - ${et.slice(11, 16)}`,
          name: s.resourceName,
          coach: s.coachName || '',
          booked: s.bookedCount, cap: s.capacity,
          ended: new Date(et) < now,
          status: new Date(st) > now ? '即将开始' : new Date(et) < now ? '已结束' : '进行中',
        }
      })
      // 未结束的排前面(按开始时间),已结束垫底
      .sort((a, b) => (a.ended - b.ended) || a.time.localeCompare(b.time))
      .slice(0, 5)
  } catch (err) { console.warn('[工作台] 今日场次加载失败', err) }
}

// role就绪后拉取榜单数据(admin的userInfo在布局层补拉,首帧时role还是member)
watch(role, v => {
  if (v) {
    loadDashboards()
    loadTodaySessions()
    loadCalendar()
    loadRecommend()
  }
}, { immediate: true })

function todayISO() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const heatOption = computed(() => ({
  grid: { top: 14, left: 8, right: 12, bottom: 46, containLabel: true },
  tooltip: {
    backgroundColor: '#1d2129',
    borderColor: 'rgba(255,255,255,0.1)',
    textStyle: { color: '#d6dae1' },
    formatter: p => `${heatDays[p.data[0]]} ${heatSlots[p.data[1]]} 时段<br/>预约负荷 ${p.data[2]}`,
  },
  xAxis: { type: 'category', data: heatDays, splitArea: { show: true }, ...AXIS },
  yAxis: { type: 'category', data: heatSlots, ...AXIS },
  visualMap: {
    min: 0,
    max: 100,
    calculable: false,
    orient: 'horizontal',
    left: 'center',
    bottom: 0,
    itemWidth: 10,
    itemHeight: 90,
    textStyle: { color: '#7a8494' },
    inRange: { color: ['#1c2027', '#43260f', '#a63c14', '#ff5b2e', '#ffb86b'] },
  },
  series: [
    {
      type: 'heatmap',
      data: heatData.value,
      itemStyle: { borderColor: '#12141a', borderWidth: 2, borderRadius: 3 },
      emphasis: { itemStyle: { shadowBlur: 6, shadowColor: 'rgba(255,91,46,0.5)' } },
    },
  ],
}))

function ringStyle(pct) {
  const deg = Math.max(0, Math.min(100, pct)) * 3.6
  return { background: `conic-gradient(var(--c, #ff5b2e) ${deg}deg, rgba(255,255,255,0.08) 0deg)` }
}
</script>

<template>
  <div class="cockpit">
    <!-- 顶部横幅 -->
    <section class="hero">
      <div class="hero-main">
        <div class="hero-eyebrow">
          {{ greetingText }}，{{ user?.nickname || '用户' }} · {{ roleText[role] }} · {{ todayText }}
        </div>
        <h1 class="hero-title">{{ sloganMap[role] }}</h1>
        <div class="hero-actions">
          <button v-for="a in quickActions" :key="a.path" class="hero-btn" type="button" @click="router.push(a.path)">
            <component :is="a.icon" :size="15" :stroke-width="2" />
            {{ a.label }}
          </button>
        </div>
      </div>
      <div class="hero-meters">
        <div v-for="m in heroMeters" :key="m.label" class="meter">
          <b>{{ m.value }}</b>
          <span>{{ m.label }}</span>
        </div>
      </div>
      <PulseLine class="hero-pulse" />
    </section>

    <!-- KPI 行 -->
    <section class="kpi-grid">
      <div v-for="k in kpis" :key="k.label" class="kpi">
        <template v-if="k.percent !== undefined">
          <div class="kpi-ring" :style="ringStyle(k.percent)">
            <i><b>{{ k.percent }}</b><small>%</small></i>
          </div>
          <div class="kpi-meta">
            <span class="kpi-label">{{ k.label }}</span>
            <em class="kpi-delta" :class="{ up: k.delta > 0, down: k.delta < 0 }">
              <template v-if="k.delta > 0">+{{ k.delta }}%</template>
              <template v-else-if="k.delta < 0">{{ k.delta }}%</template>
              <template v-else>—</template>
              较上周
            </em>
          </div>
        </template>
        <template v-else>
          <div class="kpi-icon" :class="`is-${k.accent}`">
            <component :is="k.icon" :size="20" :stroke-width="1.9" />
          </div>
          <div class="kpi-meta">
            <span class="kpi-label">{{ k.label }}</span>
            <div class="kpi-value">
              <b>{{ k.value }}</b>
              <small>{{ k.unit }}</small>
            </div>
            <em class="kpi-delta" :class="{ up: k.delta > 0, down: k.delta < 0 }">
              <template v-if="k.delta > 0"><TrendingUp :size="11" />+{{ k.delta }}</template>
              <template v-else-if="k.delta < 0"><TrendingDown :size="11" />{{ k.delta }}</template>
              <template v-else>—</template>
            </em>
          </div>
        </template>
      </div>
    </section>

    <!-- 为你推荐(会员,协同过滤) -->
    <section v-if="role === 'member' && recItems.length" class="rec-section">
      <div class="rec-head">
        <b>{{ recFallback === 'hot' ? '本周热门' : '为你推荐' }}</b>
        <span>{{ recFallback === 'hot' ? '按全站预约热度' : '基于与你偏好相似的会员' }} · 点击卡片直达预约</span>
      </div>
      <div class="rec-scroll">
        <button
          v-for="r in recItems"
          :key="r.resourceId"
          class="rec-card"
          type="button"
          :style="r.imageUrl ? { backgroundImage: `url(${r.imageUrl})` } : {}"
          @click="router.push(`/resources?focus=${r.resourceId}`)"
        >
          <span class="rec-type">{{ recTypeText(r.type) }}</span>
          <b class="rec-name">{{ r.name }}</b>
          <span class="rec-loc">{{ r.location || '' }}</span>
        </button>
      </div>
    </section>

    <!-- 趋势 + 教练榜 -->
    <section class="grid-a">
      <div class="card trend-card">
        <div class="card-head">
          <span class="card-title">{{ trendTitle }}</span>
          <span class="card-hint">实时 <i class="live-dot" /></span>
        </div>
        <BaseChart :option="trendOption" height="266px" />

        <!-- 团课日历:填充趋势图下方 -->
        <div v-if="calSlots.length" class="cal-wrap">
          <div class="cal-head">
            <span class="cal-title">团课日历</span>
            <span class="cal-hint">未来 7 天 · 点击课程可前往预约</span>
          </div>
          <div class="cal-days">
            <button
              v-for="d in calDays"
              :key="d.value"
              class="cal-day"
              :class="{ active: calDay === d.value, empty: !d.count }"
              type="button"
              @click="calDay = d.value"
            >
              <b>{{ d.label }}</b>
              <span>{{ d.count ? d.count + ' 场' : '无' }}</span>
            </button>
          </div>
          <div class="cal-rows">
            <div v-if="!calRows.length" class="cal-empty">该日暂无团课</div>
            <button v-for="s in calRows" :key="s.slotId" class="cal-row" type="button" @click="router.push('/resources')">
              <span class="cal-time">{{ calTime(s) }}</span>
              <b class="cal-name">{{ s.resourceName }}</b>
              <span class="cal-coach">{{ s.coachName || '待定' }}</span>
              <span class="cal-rem" :class="{ few: s.remaining <= 3 }">余 {{ s.remaining }}</span>
            </button>
          </div>
        </div>
      </div>
      <div class="card">
        <div class="card-head">
          <span class="card-title">教练评分榜</span>
          <span class="card-hint">10分制 · 8分及以上为金牌</span>
        </div>
        <ul class="rank-list">
          <li v-for="(c, i) in coachRank" :key="c.name" class="rank-item">
            <span class="rank-no" :class="{ top: i === 0 }">{{ String(i + 1).padStart(2, '0') }}</span>
            <span class="rank-avatar">{{ c.name[0] }}</span>
            <div class="rank-body">
              <div class="rank-line">
                <b>{{ c.name }}</b>
                <Crown v-if="c.tag" :size="13" class="crown" />
                <span class="rank-score">{{ c.score }}</span>
              </div>
              <div class="rank-bar"><i :style="{ width: c.pct + '%' }" /></div>
            </div>
            <span class="rank-sessions">{{ c.sessions }} 课</span>
          </li>
        </ul>
      </div>
    </section>

    <!-- 热力 + 课程榜 + 实时动态 -->
    <section class="grid-b">
      <div class="card">
        <div class="card-head">
          <span class="card-title">本周排课热力</span>
          <span class="card-hint">预约负荷</span>
        </div>
        <BaseChart :option="heatOption" height="266px" />
      </div>
      <div class="card">
        <div class="card-head">
          <span class="card-title">课程与场地热度</span>
          <span class="card-hint">按有效预约量</span>
        </div>
        <ul class="course-list">
          <li v-for="(c, i) in courseRank" :key="c.name" class="course-item">
            <span class="rank-no">{{ String(i + 1).padStart(2, '0') }}</span>
            <div class="course-body">
              <div class="course-line">
                <b class="course-name">{{ c.name }}</b>
                <span class="course-count">{{ c.count }} 单</span>
              </div>
              <div class="rank-bar"><i :style="{ width: c.pct + '%' }" /></div>
            </div>
            <el-tag :type="typeTag[c.type]" effect="dark" size="small" round class="type-tag">{{ c.type }}</el-tag>
          </li>
        </ul>
      </div>
      <div class="card feed-card">
        <div class="card-head">
          <span class="card-title">实时动态</span>
          <span class="card-hint live"><i class="live-dot" />LIVE</span>
        </div>
        <TransitionGroup name="feed" tag="ul" class="feed-list">
          <li v-for="it in feed" :key="it.id" class="feed-item">
            <span class="feed-tag" :class="`t-${it.type}`">{{ it.tag }}</span>
            <span class="feed-text">{{ it.text }}</span>
            <span class="feed-time">{{ it.time }}</span>
          </li>
        </TransitionGroup>
      </div>
    </section>

    <!-- 今日场次 + 目标 -->
    <section class="grid-a">
      <div class="card">
        <div class="card-head">
          <span class="card-title">今日场次速览</span>
          <button class="more-btn" type="button" @click="router.push('/bookings')">
            全部<ArrowRight :size="13" />
          </button>
        </div>
        <ul class="session-list">
          <li v-for="s in sessions" :key="s.time + s.name" class="session-item">
            <span class="session-time">{{ s.time }}</span>
            <div class="session-body">
              <b>{{ s.name }}</b>
              <span class="session-coach">{{ s.coach }}</span>
            </div>
            <div class="session-cap">
              <div class="rank-bar"><i :style="{ width: Math.round((s.booked / s.cap) * 100) + '%' }" /></div>
              <span>{{ s.booked }}/{{ s.cap }}</span>
            </div>
            <el-tag :type="statusTag[s.status]" effect="dark" size="small" round>{{ s.status }}</el-tag>
          </li>
        </ul>
      </div>
      <div class="card goal-card" v-if="role === 'member'">
        <div class="card-head">
          <span class="card-title">出勤与信用</span>
          <Trophy :size="16" class="trophy" />
        </div>
        <div class="goal-ring" :style="ringStyle(myStats.attendanceRate ?? 100)">
          <div class="goal-inner">
            <b>{{ myStats.attendanceRate ?? 100 }}<small>%</small></b>
            <span>出勤率</span>
          </div>
        </div>
        <div class="goal-subs">
          <div class="goal-sub">
            <b>{{ myStats.completedCount ?? 0 }}</b>
            <span>累计训练</span>
          </div>
          <div class="goal-sub">
            <b>{{ myStats.creditScore ?? '—' }}</b>
            <span>信用分</span>
          </div>
        </div>
      </div>
      <div class="card goal-card" v-else>
        <div class="card-head">
          <span class="card-title">核销率</span>
          <Trophy :size="16" class="trophy" />
        </div>
        <div class="goal-ring" :style="ringStyle(myStats.checkinRate ?? 0)">
          <div class="goal-inner">
            <b>{{ myStats.checkinRate ?? 0 }}<small>%</small></b>
            <span>已完成 / (已完成+爽约)</span>
          </div>
        </div>
        <div class="goal-subs">
          <div class="goal-sub">
            <b>{{ myStats.totalBookings ?? myStats.totalSlots ?? '—' }}</b>
            <span>{{ role === 'admin' ? '累计预约' : '累计排班' }}</span>
          </div>
          <div class="goal-sub">
            <b>{{ myStats.taughtCount ?? myStats.todayBookings ?? '—' }}</b>
            <span>{{ role === 'admin' ? '今日预约' : '带课人次' }}</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 业务闭环 -->
    <section class="loop-strip">
      <div class="loop-head">
        <span class="live-dot" />
        <strong>业务闭环</strong>
        <span>每一步都有系统兜底</span>
      </div>
      <div class="loop-steps">
        <template v-for="(step, i) in bizLoop" :key="step">
          <span class="loop-step">{{ step }}</span>
          <MoveRight v-if="i < bizLoop.length - 1" :size="15" class="loop-arrow" />
        </template>
      </div>
    </section>
  </div>
</template>

<style scoped>
/* ===== 驾驶舱整体:撑满主区,暗底 ===== */
.cockpit {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    radial-gradient(ellipse 600px 300px at 0% 0%, rgba(45, 95, 139, 0.08), transparent 60%),
    #0e1013;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
  min-width: 0;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.card-title {
  font-size: 14px;
  font-weight: 700;
  color: #e8eaee;
  letter-spacing: 0.5px;
}

.card-hint {
  font-size: 12px;
  color: #667080;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.card-hint.live {
  color: var(--sf-accent);
  font-weight: 700;
  letter-spacing: 1px;
}

.live-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--sf-accent);
  animation: live-pulse 1.6s ease-out infinite;
}

@keyframes live-pulse {
  0% { box-shadow: 0 0 0 0 rgba(255, 91, 46, 0.55); }
  70% { box-shadow: 0 0 0 7px rgba(255, 91, 46, 0); }
  100% { box-shadow: 0 0 0 0 rgba(255, 91, 46, 0); }
}

/* ===== 顶部横幅 ===== */
.hero {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 22px 26px 34px;
  border-radius: var(--sf-radius);
  background: linear-gradient(118deg, #171a20 0%, #1d222b 60%, #2b1d15 100%);
  border: 1px solid rgba(255, 255, 255, 0.07);
  overflow: hidden;
}
.hero::after {
  content: '';
  position: absolute;
  right: -60px;
  top: -80px;
  width: 230px;
  height: 230px;
  border-radius: 50%;
  background: rgba(255, 91, 46, 0.08);
}
.hero-main {
  position: relative;
  z-index: 1;
}
.hero-eyebrow {
  font-size: 12.5px;
  color: #7a8494;
}
.hero-title {
  margin: 10px 0 14px;
  font-family: var(--sf-display-font);
  font-size: 30px;
  font-weight: 400;
  letter-spacing: 2px;
  color: #f2f4f7;
}
.hero-actions {
  display: flex;
  gap: 10px;
}
.hero-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.16);
  background: rgba(255, 255, 255, 0.05);
  color: #d6dae1;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.hero-btn:hover {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}
.hero-meters {
  position: relative;
  z-index: 1;
  display: flex;
  gap: 30px;
  flex-shrink: 0;
}
.meter {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 0 6px;
}
.meter b {
  font-size: 21px;
  font-weight: 800;
  color: #fff;
  letter-spacing: 0.5px;
}
.meter span {
  font-size: 12px;
  color: #7a8494;
}
.hero-pulse {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  opacity: 0.5;
  pointer-events: none;
}

/* ===== KPI ===== */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 12px;
}
.kpi {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 14px 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  transition: border-color 0.2s;
}
.kpi:hover {
  border-color: rgba(255, 91, 46, 0.35);
}
.kpi-icon {
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 11px;
}
.kpi-icon.is-orange { color: #ff7d59; background: rgba(255, 91, 46, 0.14); }
.kpi-icon.is-blue { color: #7dabd8; background: rgba(91, 155, 213, 0.14); }
.kpi-icon.is-teal { color: #5ad4bd; background: rgba(62, 200, 176, 0.13); }
.kpi-icon.is-amber { color: #ffc07a; background: rgba(255, 184, 107, 0.13); }
.kpi-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.kpi-label {
  font-size: 12px;
  color: #7a8494;
  white-space: nowrap;
}
.kpi-value {
  display: flex;
  align-items: baseline;
  gap: 3px;
}
.kpi-value b {
  font-size: 20px;
  font-weight: 800;
  color: #f2f4f7;
}
.kpi-value small {
  font-size: 11px;
  color: #667080;
}
.kpi-delta {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-style: normal;
  font-size: 11px;
  color: #667080;
}
.kpi-delta.up { color: #3ec8b0; }
.kpi-delta.down { color: #ff7d59; }

/* 进度环 KPI */
.kpi-ring {
  width: 54px;
  height: 54px;
  flex-shrink: 0;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}
.kpi-ring::before {
  content: '';
  position: absolute;
  inset: 5px;
  border-radius: 50%;
  background: #16191f;
}
.kpi-ring i {
  position: relative;
  display: flex;
  align-items: baseline;
  font-style: normal;
}
.kpi-ring b {
  font-size: 14px;
  font-weight: 800;
  color: #f2f4f7;
}
.kpi-ring small {
  font-size: 9px;
  color: #7a8494;
}

/* ===== 为你推荐(协同过滤) ===== */
.rec-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.rec-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.rec-head b {
  font-size: 15px;
  color: #f2f4f7;
}
.rec-head span {
  font-size: 12px;
  color: #7a8494;
}
.rec-scroll {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
  scrollbar-width: thin;
  scrollbar-color: #333a45 transparent;
}
.rec-card {
  position: relative;
  flex-shrink: 0;
  width: 190px;
  height: 100px;
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background-color: #16191f;
  background-size: cover;
  background-position: center;
  overflow: hidden;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  align-items: flex-start;
  gap: 2px;
  padding: 10px 12px;
  font-family: inherit;
  text-align: left;
  transition: transform 0.18s, border-color 0.18s, box-shadow 0.18s;
}
.rec-card::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(14, 16, 19, 0.08) 30%, rgba(14, 16, 19, 0.92) 100%);
  transition: transform 0.25s;
}
.rec-card:hover {
  transform: translateY(-3px);
  border-color: rgba(255, 91, 46, 0.55);
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.4);
}
.rec-card:hover::before { transform: scale(1.05); }
.rec-type {
  position: absolute;
  top: 8px;
  left: 10px;
  z-index: 1;
  font-size: 10.5px;
  color: #ff8f6f;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgba(255, 143, 111, 0.3);
  border-radius: 999px;
  padding: 1px 9px;
}
.rec-name {
  position: relative;
  z-index: 1;
  max-width: 100%;
  font-size: 13.5px;
  font-weight: 600;
  color: #f2f4f7;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.6);
}
.rec-loc {
  position: relative;
  z-index: 1;
  max-width: 100%;
  font-size: 11px;
  color: rgba(220, 226, 235, 0.75);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rec-loc:empty { display: none; }

/* ===== 布局网格 ===== */
.grid-a {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: 14px;
}
.grid-b {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 14px;
}

/* ===== 榜单 ===== */
.rank-list,
.course-list,
.session-list,
.feed-list {
  list-style: none;
  margin: 0;
  padding: 0;
}
.rank-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 9px 2px;
}
.rank-no {
  font-size: 15px;
  font-weight: 800;
  color: #3a414d;
  font-family: var(--sf-display-font);
  width: 24px;
  flex-shrink: 0;
}
.rank-no.top {
  color: var(--sf-accent);
}
.rank-avatar {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border-radius: 9px;
  background: rgba(255, 91, 46, 0.15);
  color: #ff7d59;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
}
.rank-body {
  flex: 1;
  min-width: 0;
}
.rank-line {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 5px;
}
.rank-line b {
  font-size: 13px;
  color: #d6dae1;
  font-weight: 600;
}
.crown {
  color: #ffb86b;
  flex-shrink: 0;
}
.rank-score {
  margin-left: auto;
  font-size: 12.5px;
  font-weight: 700;
  color: #ffb86b;
}
.rank-bar {
  height: 4px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.07);
  overflow: hidden;
}
.rank-bar i {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: linear-gradient(90deg, #a63c14, #ff5b2e, #ffb86b);
}
.rank-sessions {
  flex-shrink: 0;
  font-size: 11.5px;
  color: #667080;
  width: 44px;
  text-align: right;
}

/* ===== 课程榜 ===== */
.course-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 8.5px 2px;
}
.course-body {
  flex: 1;
  min-width: 0;
}
.course-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 5px;
}
.course-name {
  font-size: 13px;
  color: #d6dae1;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.course-count {
  font-size: 11.5px;
  color: #667080;
  flex-shrink: 0;
  margin-left: 10px;
}
.type-tag {
  flex-shrink: 0;
}

/* ===== 实时动态 ===== */
.feed-list {
  height: 262px;
  overflow: hidden;
}
.feed-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.feed-tag {
  flex-shrink: 0;
  width: 40px;
  text-align: center;
  font-size: 11px;
  padding: 2.5px 0;
  border-radius: 999px;
  border: 1px solid;
}
.feed-tag.t-primary { color: #ff8f6f; border-color: rgba(255, 91, 46, 0.4); background: rgba(255, 91, 46, 0.1); }
.feed-tag.t-success { color: #5ad4bd; border-color: rgba(62, 200, 176, 0.35); background: rgba(62, 200, 176, 0.09); }
.feed-tag.t-info { color: #8fa3c4; border-color: rgba(143, 163, 196, 0.3); background: rgba(143, 163, 196, 0.08); }
.feed-tag.t-warning { color: #ffc07a; border-color: rgba(255, 184, 107, 0.35); background: rgba(255, 184, 107, 0.09); }
.feed-tag.t-danger { color: #ff8fa8; border-color: rgba(255, 143, 168, 0.35); background: rgba(255, 143, 168, 0.09); }
.feed-text {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  color: #aab2bf;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.feed-time {
  flex-shrink: 0;
  font-size: 11px;
  color: #565f6e;
}
.feed-enter-active {
  transition: all 0.5s ease;
}
.feed-enter-from {
  opacity: 0;
  transform: translateY(-14px);
}
.feed-move {
  transition: transform 0.5s ease;
}
.feed-leave-active {
  position: absolute;
  visibility: hidden;
}

/* ===== 今日场次 ===== */
.session-item {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 10px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.05);
}
.session-item:last-child {
  border-bottom: none;
}
.session-time {
  flex-shrink: 0;
  width: 96px;
  font-size: 12.5px;
  color: #8a92a0;
  font-variant-numeric: tabular-nums;
}
.session-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.session-body b {
  font-size: 13px;
  color: #d6dae1;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-coach {
  font-size: 11.5px;
  color: #667080;
}
.session-cap {
  flex-shrink: 0;
  width: 120px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.session-cap .rank-bar {
  flex: 1;
}
.session-cap span {
  font-size: 11px;
  color: #8a92a0;
  font-variant-numeric: tabular-nums;
}

/* ===== 目标卡 ===== */
.goal-card {
  display: flex;
  flex-direction: column;
}

/* ===== 团课日历(趋势卡内,填满图表下方) ===== */
.trend-card {
  display: flex;
  flex-direction: column;
}
.cal-wrap {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed rgba(255, 255, 255, 0.08);
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}
.cal-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 10px;
}
.cal-title { font-size: 13.5px; font-weight: 700; color: #f2f4f7; }
.cal-hint { font-size: 11px; color: #667080; }
.cal-days {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.cal-day {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  min-width: 62px;
  padding: 7px 10px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: rgba(255, 255, 255, 0.03);
  cursor: pointer;
  transition: all 0.15s;
  font-family: inherit;
}
.cal-day b { font-size: 12.5px; color: #aab2bf; }
.cal-day span { font-size: 10.5px; color: #667080; }
.cal-day.active {
  background: rgba(255, 91, 46, 0.14);
  border-color: var(--sf-accent);
}
.cal-day.active b, .cal-day.active span { color: #ff8f6f; }
.cal-day.empty { opacity: 0.45; }
.cal-rows {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
  min-height: 120px;
  overflow-y: auto;
  padding-right: 4px;
}
.cal-empty {
  text-align: center;
  color: #667080;
  font-size: 13px;
  padding: 26px 0;
}
.cal-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 9px 14px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.05);
  background: rgba(255, 255, 255, 0.02);
  cursor: pointer;
  transition: all 0.15s;
  font-family: inherit;
  text-align: left;
}
.cal-row:hover {
  border-color: rgba(255, 91, 46, 0.4);
  background: rgba(255, 91, 46, 0.05);
}
.cal-time {
  font-size: 13.5px;
  font-weight: 700;
  color: #ff8f6f;
  font-variant-numeric: tabular-nums;
  width: 44px;
}
.cal-name {
  flex: 1;
  font-size: 13px;
  color: #e8eaee;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cal-coach { font-size: 11.5px; color: #8a92a0; }
.cal-rem { font-size: 11.5px; color: #7a8494; font-variant-numeric: tabular-nums; }
.cal-rem.few { color: #ffb86b; }
.trophy {
  color: #ffb86b;
}
.goal-ring {
  width: 148px;
  height: 148px;
  margin: 10px auto 6px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
}
.goal-ring::before {
  content: '';
  position: absolute;
  inset: 12px;
  border-radius: 50%;
  background: #16191f;
}
.goal-inner {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}
.goal-inner b {
  font-size: 30px;
  font-weight: 800;
  color: #f2f4f7;
}
.goal-inner b small {
  font-size: 14px;
  color: #7a8494;
}
.goal-inner span {
  font-size: 11.5px;
  color: #7a8494;
}
.goal-subs {
  display: flex;
  justify-content: space-around;
  margin-top: 8px;
}
.goal-sub {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}
.goal-sub b {
  font-size: 15px;
  font-weight: 700;
  color: #d6dae1;
}
.goal-sub span {
  font-size: 11.5px;
  color: #667080;
}

.more-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  border: none;
  background: none;
  color: #7a8494;
  font-size: 12px;
  cursor: pointer;
  padding: 0;
}
.more-btn:hover {
  color: var(--sf-accent);
}

/* ===== 业务闭环 ===== */
.loop-strip {
  background: linear-gradient(120deg, #171a20, #211812);
  border: 1px solid rgba(255, 255, 255, 0.07);
  border-radius: var(--sf-radius);
  padding: 16px 20px;
  color: #fff;
}
.loop-head {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--sf-accent);
  margin-bottom: 11px;
}
.loop-head strong {
  letter-spacing: 1px;
}
.loop-head span {
  color: #667080;
  font-size: 12px;
}
.loop-steps {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.loop-step {
  padding: 5px 13px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 999px;
  font-size: 12px;
  color: #aab2bf;
}
.loop-arrow {
  color: var(--sf-accent);
  flex-shrink: 0;
}

/* ===== 响应式 ===== */
@media (max-width: 1200px) {
  .kpi-grid {
    grid-template-columns: repeat(3, 1fr);
  }
  .grid-a,
  .grid-b {
    grid-template-columns: 1fr 1fr;
  }
}
@media (max-width: 900px) {
  .kpi-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .grid-a,
  .grid-b {
    grid-template-columns: 1fr;
  }
  .hero {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
