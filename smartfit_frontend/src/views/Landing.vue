<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowRight,
  BookOpen,
  CalendarCheck,
  Check,
  ChevronUp,
  Dumbbell,
  Flame,
  MapPin,
  Medal,
  MoveRight,
  ScanLine,
  ShieldCheck,
  Sparkles,
  Star,
  Target,
  Users,
  Zap,
} from 'lucide-vue-next'
import BaseChart from '@/components/BaseChart.vue'
import PulseLine from '@/components/PulseLine.vue'
import SquatFigure from '@/components/SquatFigure.vue'
import request from '@/api/request'

const router = useRouter()

/* ===== 真实数据(免登录公开接口) ===== */
const landing = ref(null)
onMounted(async () => {
  try {
    landing.value = await request.get('/stats/landing')
    startCount()
  } catch { /* 接口失败保持0值展示 */ }
})

/* ===== 数字滚动(数据到达后驱动) ===== */
const counters = computed(() => {
  const d = landing.value || {}
  return [
    { value: Number(d.coachCount) || 0, suffix: ' 位', label: '认证教练' },
    { value: Number(d.courseCount) || 0, suffix: ' 门', label: '在售课程资源' },
    { value: Number(d.memberCount) || 0, suffix: ' 位', label: '注册会员' },
    { value: Number(d.totalBookings) || 0, suffix: '+', label: '累计训练预约' },
  ]
})
const shown = ref([0, 0, 0, 0])
let countTimer = null
function startCount() {
  clearInterval(countTimer)
  const step = () => {
    let done = true
    counters.value.forEach((c, i) => {
      if (shown.value[i] < c.value) {
        shown.value[i] = Math.min(c.value, shown.value[i] + Math.max(1, Math.ceil(c.value / 30)))
        if (shown.value[i] < c.value) done = false
      }
    })
    if (done) clearInterval(countTimer)
  }
  countTimer = setInterval(step, 40)
}

/* ===== 时段热度图(真实数据) ===== */
const heatOption = computed(() => {
  const heat = landing.value?.hourlyHeat || []
  return {
    grid: { top: 22, left: 4, right: 6, bottom: 4, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: '#1d2129',
      borderColor: 'rgba(255,255,255,0.1)',
      textStyle: { color: '#d6dae1' },
      formatter: p => `${p[0].name} 时段 · ${p[0].value} 单预约`,
    },
    xAxis: {
      type: 'category',
      data: heat.map(h => h.range),
      axisTick: { show: false },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.12)' } },
      axisLabel: { color: '#7a8494' },
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.05)' } },
      axisLabel: { color: '#7a8494' },
    },
    series: [
      {
        type: 'bar',
        data: heat.map(h => h.count),
        barWidth: '44%',
        itemStyle: {
          borderRadius: [4, 4, 0, 0],
          color: {
            type: 'linear', x: 0, y: 0, x2: 0, y2: 1,
            colorStops: [
              { offset: 0, color: '#ffb86b' },
              { offset: 1, color: '#ff5b2e' },
            ],
          },
        },
      },
    ],
  }
})

/* ===== 内容数据(真实) ===== */
const venues = computed(() => landing.value?.venues || [])
const hotCourses = computed(() => landing.value?.hotCourses || [])
const news = computed(() => landing.value?.events || [])
const typeText = { group: '团课', pt: '私教' }

const features = [
  { icon: CalendarCheck, title: '一键预约', desc: '团课、私教与场地三类资源统一预约，开放时段与剩余名额实时可见。' },
  { icon: Zap, title: '冲突检测', desc: '会员、教练、场地、容量四维校验，并发下单只成功一笔，名额分配绝不出错。' },
  { icon: ScanLine, title: '到店核销', desc: '专属签到码到店核销，出勤记录有据可查，爽约自动进入信用体系。' },
  { icon: Medal, title: '等级权益', desc: '普通与 VIP 会员权益全部配置化，折扣、预约上限与专属资源一目了然。' },
  { icon: Sparkles, title: '智能问答', desc: '基于可信知识库的 RAG 问答，回答附带引用来源，无依据明确拒答。' },
  { icon: Target, title: '训练目标', desc: 'VIP 专享 AI 健身计划，输入目标即可获得附引用依据的周训练安排。' },
]

const solutions = [
  {
    tag: 'FOR MEMBERS',
    tone: 'orange',
    title: '会员端：把训练安排明白',
    desc: '从找课、约课到核销评价，一个入口完成全部动作。',
    points: ['组合条件查课，按教练/时段/类型筛选', '余额支付 + 等级折扣，取消自动退款', '课前提醒与场次公告，不错过每一节课', '课后评价与个人训练报告'],
  },
  {
    tag: 'FOR OPERATORS',
    tone: 'blue',
    title: '运营端：让场馆高效运转',
    desc: '资源、排期、审核与统计统一管理，数据驱动运营决策。',
    points: ['时段模板批量生成未来一周场次', '预约审核、停课级联取消与候补递补', '利用率、爽约率、营收统计可视化', '操作日志全留痕，异常流程可回溯'],
  },
]

const advantages = [
  { icon: ShieldCheck, title: '并发安全引擎', desc: '乐观锁扣减名额 + 数据库唯一约束兜底，高峰期两笔并发请求仅一笔成功，答辩演示可复现。' },
  { icon: BookOpen, title: 'RAG 可信问答', desc: '回答强制展示引用来源，检索无依据直接拒答，对抗大模型幻觉，知识管线全程可视化。' },
  { icon: Flame, title: '信用与权益体系', desc: '信用分约束爽约行为，等级权益全部配置化驱动，新增等级零代码改动。' },
]

/* ===== 滚动渐显 + 回顶 ===== */
const showTop = ref(false)
function onScroll() {
  showTop.value = window.scrollY > 500
}
function toTop() {
  window.scrollTo({ top: 0, behavior: 'smooth' })
}
function goRegister() {
  router.push('/register')
}
function goLogin() {
  router.push('/login')
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  const els = document.querySelectorAll('.reveal')
  if (!('IntersectionObserver' in window)) {
    els.forEach(el => el.classList.add('in'))
    return
  }
  const io = new IntersectionObserver(
    entries => {
      entries.forEach(e => {
        if (e.isIntersecting) {
          e.target.classList.add('in')
          io.unobserve(e.target)
        }
      })
    },
    { threshold: 0.1 },
  )
  els.forEach(el => io.observe(el))
})
onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  clearInterval(countTimer)
})
</script>

<template>
  <div class="landing">
    <!-- ===== 顶部导航 ===== -->
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand">
          <div class="brand-mark"><Dumbbell :size="18" :stroke-width="2.2" /></div>
          <div class="brand-text">
            <strong>智练健身</strong>
            <span>SMARTFIT GYM</span>
          </div>
        </div>
        <nav class="topnav">
          <a href="#data">平台数据</a>
          <a href="#features">产品能力</a>
          <a href="#solutions">解决方案</a>
          <a href="#news">实时动态</a>
        </nav>
        <div class="topbar-actions">
          <button class="btn btn-ghost" @click="goLogin">登录</button>
          <button class="btn btn-primary" @click="goRegister">免费注册</button>
        </div>
      </div>
    </header>

    <main>
      <!-- ===== Hero ===== -->
      <section class="hero">
        <div class="hero-inner">
          <div class="hero-copy">
            <span class="eyebrow"><Sparkles :size="13" :stroke-width="2" />基于 RAG 的智能健身房管理平台</span>
            <h1 class="hero-title">智练健身<br /><em>让每一次训练</em>都值得</h1>
            <p class="hero-desc">
              团课、私教与场地的一站式预约管理平台，覆盖资源发布、时段排期、预约核销到评价统计的完整业务闭环，
              并内置可信知识库驱动的智能健身问答。
            </p>
            <div class="hero-cta">
              <button class="btn btn-primary lg" @click="goRegister">
                免费注册<ArrowRight :size="17" />
              </button>
              <button class="btn btn-outline lg" @click="goLogin">登录已有账号</button>
            </div>
            <div class="hero-trust">
              <span class="trust-dot" />
              <span>今日已有 <b>{{ landing?.todayBookings ?? '—' }}</b> 人完成训练预约 · 教练平均 <b>{{ landing?.coachAvgScore ?? '—' }}</b> 分 · 场馆当前开放中</span>
            </div>
          </div>
          <div class="hero-visual">
            <SquatFigure class="hero-figure" />
            <div class="float-chip chip-a">
              <CalendarCheck :size="14" :stroke-width="2" />预约成功
            </div>
            <div class="float-chip chip-b">
              <ScanLine :size="14" :stroke-width="2" />核销完成
            </div>
            <div class="float-chip chip-c">
              <Star :size="14" :stroke-width="2" />{{ landing?.coachAvgScore ?? '—' }} 分
            </div>
          </div>
        </div>
        <PulseLine class="hero-pulse" />
      </section>

      <!-- ===== 平台数据 ===== -->
      <section id="data" class="section">
        <div class="container">
          <div class="data-grid">
            <div v-for="(c, i) in counters" :key="c.label" class="data-item reveal">
              <div class="data-value">
                <b>{{ shown[i].toLocaleString() }}</b><span>{{ c.suffix }}</span>
              </div>
              <div class="data-label">{{ c.label }}</div>
            </div>
          </div>
          <div class="data-extra">
            <div class="data-card reveal">
              <div class="data-card-title">时段热度 <em class="live-mark">实时数据</em></div>
              <BaseChart :option="heatOption" height="216px" />
            </div>
            <div class="data-card reveal">
              <div class="data-card-title">热门课程 <em class="live-mark">按预约量</em></div>
              <div class="hot-grid">
                <div v-for="h in hotCourses" :key="h.name" class="hot-card"
                  :style="h.image ? { backgroundImage: `url(${h.image})` } : {}">
                  <span class="hot-type">{{ typeText[h.type] || h.type }}</span>
                  <div class="hot-meta">
                    <b>{{ h.name }}</b>
                    <span>{{ h.booked }} 人次预约</span>
                  </div>
                </div>
              </div>
            </div>
          </div>
          <div class="venue-line reveal">
            <span class="venue-line-label"><MapPin :size="14" :stroke-width="2" />场馆设施</span>
            <span v-for="v in venues" :key="v" class="venue-pill">{{ v }}</span>
          </div>
        </div>
      </section>

      <!-- ===== 产品能力 ===== -->
      <section id="features" class="section section-alt">
        <div class="container">
          <div class="sec-head reveal">
            <span class="eyebrow">产品能力</span>
            <h2 class="sec-title">从约课到计划，完整训练链路</h2>
            <p class="sec-sub">六大核心模块协同，让训练安排规范、透明、可追溯。</p>
          </div>
          <div class="feature-grid">
            <article
              v-for="(f, i) in features"
              :key="f.title"
              class="feature-card reveal"
              :style="{ '--d': i * 0.06 + 's' }"
            >
              <span class="feature-icon"><component :is="f.icon" :size="22" :stroke-width="1.8" /></span>
              <h3 class="feature-title">{{ f.title }}</h3>
              <p class="feature-desc">{{ f.desc }}</p>
            </article>
          </div>
        </div>
      </section>

      <!-- ===== 解决方案 ===== -->
      <section id="solutions" class="section">
        <div class="container">
          <div class="sec-head reveal">
            <span class="eyebrow">解决方案</span>
            <h2 class="sec-title">为两类用户，各自做对的事</h2>
            <p class="sec-sub">会员安心训练，运营高效管馆，同一平台不同视角。</p>
          </div>
          <div class="sol-grid">
            <article
              v-for="(s, i) in solutions"
              :key="s.tag"
              class="sol-card reveal"
              :class="'tone-' + s.tone"
              :style="{ '--d': i * 0.08 + 's' }"
            >
              <span class="sol-tag">{{ s.tag }}</span>
              <h3 class="sol-title">{{ s.title }}</h3>
              <p class="sol-desc">{{ s.desc }}</p>
              <ul class="sol-points">
                <li v-for="p in s.points" :key="p">
                  <Check :size="15" :stroke-width="2.4" /><span>{{ p }}</span>
                </li>
              </ul>
            </article>
          </div>
        </div>
      </section>

      <!-- ===== 核心优势 ===== -->
      <section class="section section-alt">
        <div class="container">
          <div class="sec-head reveal">
            <span class="eyebrow">核心优势</span>
            <h2 class="sec-title">为什么选择智练</h2>
            <p class="sec-sub">工程级的并发保障与可信智能，不只是课设。</p>
          </div>
          <div class="adv-grid">
            <div v-for="(a, i) in advantages" :key="a.title" class="adv-item reveal" :style="{ '--d': i * 0.08 + 's' }">
              <span class="adv-icon"><component :is="a.icon" :size="24" :stroke-width="1.8" /></span>
              <h3 class="adv-title">{{ a.title }}</h3>
              <p class="adv-desc">{{ a.desc }}</p>
            </div>
          </div>
        </div>
      </section>

      <!-- ===== 实时动态 ===== -->
      <section id="news" class="section">
        <div class="container">
          <div class="sec-head reveal">
            <span class="eyebrow">实时动态</span>
            <h2 class="sec-title">场馆正在发生什么</h2>
            <p class="sec-sub">预约、核销与系统事件实时聚合，登录后可查看完整内容。</p>
          </div>
          <div class="news-panel reveal">
            <div v-for="n in news" :key="n.text" class="news-row">
              <div class="news-main">
                <span class="news-tag" :class="n.type">{{ n.tag }}</span>
                <span class="news-text">{{ n.text }}</span>
              </div>
              <span class="news-time">{{ n.time }}</span>
            </div>
          </div>
        </div>
      </section>

      <!-- ===== 业务闭环 ===== -->
      <section class="section section-alt">
        <div class="container">
          <div class="loop reveal">
            <div class="loop-head">
              <span class="trust-dot" />
              <strong>完整业务闭环</strong>
              <span>每一步都有系统兜底</span>
            </div>
            <div class="loop-steps">
              <template v-for="(s, i) in ['资源发布', '时段查询', '预约申请', '冲突校验', '审核确认', '服务核销', '评价统计']" :key="s">
                <span class="loop-step">{{ s }}</span>
                <MoveRight v-if="i < 6" :size="15" class="loop-arrow" />
              </template>
            </div>
          </div>
        </div>
      </section>

    </main>

    <!-- ===== 页脚 ===== -->
    <footer class="site-footer">
      <div class="container footer-inner">
        <div class="footer-brand">
          <div class="brand">
            <div class="brand-mark"><Dumbbell :size="16" :stroke-width="2.2" /></div>
            <strong>智练健身</strong>
          </div>
          <p>SMARTFIT GYM · 基于 RAG 的健身房管理系统</p>
        </div>
        <div class="footer-cols">
          <div class="footer-col">
            <h4>产品</h4>
            <a href="#features">产品能力</a>
            <a href="#solutions">解决方案</a>
            <a href="#data">平台数据</a>
          </div>
          <div class="footer-col">
            <h4>支持</h4>
            <a href="#news">实时动态</a>
            <a href="/login">会员登录</a>
            <a href="/register">免费注册</a>
          </div>
        </div>
      </div>
      <div class="container footer-bottom">© 2026 SMARTFIT GYM · 智练健身 · 演示数据仅供参考</div>
    </footer>

    <!-- 回顶 -->
    <transition name="fade">
      <button v-if="showTop" class="backtop" aria-label="回到顶部" @click="toTop">
        <ChevronUp :size="20" :stroke-width="2.2" />
      </button>
    </transition>
  </div>
</template>

<style scoped>
.landing {
  background:
    radial-gradient(ellipse 780px 360px at 88% -4%, rgba(255, 91, 46, 0.1), transparent 62%),
    radial-gradient(ellipse 640px 320px at 0% 4%, rgba(45, 95, 139, 0.09), transparent 60%),
    #0e1013;
  color: #e8eaee;
  scroll-behavior: smooth;
}

.container {
  max-width: 1160px;
  margin: 0 auto;
  padding: 0 24px;
}

/* ===== 按钮 ===== */
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  border: none;
  cursor: pointer;
  font-family: inherit;
  font-size: 14px;
  font-weight: 600;
  border-radius: 10px;
  padding: 9px 18px;
  transition: all 0.2s ease;
}
.btn.lg {
  padding: 13px 26px;
  font-size: 15px;
}
.btn-primary {
  background: var(--sf-accent);
  color: #fff;
  box-shadow: 0 8px 22px rgba(255, 91, 46, 0.32);
}
.btn-primary:hover {
  background: var(--sf-accent-hover);
  transform: translateY(-2px);
  box-shadow: 0 12px 28px rgba(255, 91, 46, 0.42);
}
.btn-ghost {
  background: rgba(255, 255, 255, 0.05);
  color: #d6dae1;
  border: 1px solid rgba(255, 255, 255, 0.16);
}
.btn-ghost:hover {
  border-color: var(--sf-accent);
  color: #ff8f6f;
}
.btn-outline {
  background: transparent;
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.4);
}
.btn-outline:hover {
  background: rgba(255, 255, 255, 0.08);
  border-color: #fff;
}
.btn-light {
  background: #fff;
  color: #cf3a10;
}
.btn-light:hover {
  transform: translateY(-2px);
  box-shadow: 0 10px 26px rgba(0, 0, 0, 0.35);
}

/* ===== 顶部导航 ===== */
.topbar {
  position: sticky;
  top: 0;
  z-index: 50;
  background: rgba(14, 16, 19, 0.82);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}
.topbar-inner {
  max-width: 1160px;
  margin: 0 auto;
  padding: 0 24px;
  height: 62px;
  display: flex;
  align-items: center;
  gap: 36px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
}
.brand-mark {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 9px;
  background: var(--sf-accent);
  color: #fff;
}
.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}
.brand-text strong {
  font-size: 14.5px;
  letter-spacing: 1px;
}
.brand-text span {
  font-size: 9.5px;
  letter-spacing: 2.2px;
  color: #667080;
  margin-top: 2px;
}
.topnav {
  display: flex;
  gap: 26px;
  flex: 1;
}
.topnav a {
  color: #8a92a0;
  font-size: 13.5px;
  text-decoration: none;
  transition: color 0.15s;
}
.topnav a:hover {
  color: #ff8f6f;
}
.topbar-actions {
  display: flex;
  gap: 10px;
}

/* ===== Hero ===== */
.hero {
  position: relative;
  padding: 88px 0 56px;
  overflow: hidden;
}
.hero-inner {
  max-width: 1160px;
  margin: 0 auto;
  padding: 0 24px;
  display: grid;
  grid-template-columns: 1.1fr 0.9fr;
  gap: 40px;
  align-items: center;
}
.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  letter-spacing: 1px;
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.1);
  border: 1px solid rgba(255, 91, 46, 0.28);
  border-radius: 999px;
  padding: 6px 14px;
}
.hero-title {
  font-family: var(--sf-display-font);
  font-size: 52px;
  font-weight: 400;
  line-height: 1.32;
  letter-spacing: 2px;
  color: #f2f4f7;
  margin: 22px 0 18px;
}
.hero-title em {
  font-style: normal;
  color: var(--sf-accent);
}
.hero-desc {
  font-size: 15px;
  line-height: 1.9;
  color: #9aa3b2;
  margin: 0 0 30px;
  max-width: 520px;
}
.hero-cta {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
}
.hero-trust {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-top: 26px;
  font-size: 13px;
  color: #7a8494;
}
.hero-trust b {
  color: #ffb86b;
}
.trust-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--sf-accent);
  box-shadow: 0 0 0 4px rgba(255, 91, 46, 0.18);
  animation: live-pulse 1.6s ease-out infinite;
}
@keyframes live-pulse {
  0% { box-shadow: 0 0 0 0 rgba(255, 91, 46, 0.5); }
  70% { box-shadow: 0 0 0 7px rgba(255, 91, 46, 0); }
  100% { box-shadow: 0 0 0 0 rgba(255, 91, 46, 0); }
}

.hero-visual {
  position: relative;
  display: flex;
  justify-content: center;
}
.hero-figure {
  width: min(360px, 88%);
  color: rgba(255, 255, 255, 0.92);
}
.float-chip {
  position: absolute;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 10px;
  background: rgba(22, 25, 31, 0.9);
  border: 1px solid rgba(255, 255, 255, 0.12);
  color: #d6dae1;
  font-size: 12.5px;
  animation: floaty 3.4s ease-in-out infinite;
  pointer-events: none;
}
.chip-a { top: 16%; left: 0; color: #ff8f6f; }
.chip-b { top: 46%; right: -2%; animation-delay: 0.8s; color: #5ad4bd; }
.chip-c { bottom: 10%; left: 6%; animation-delay: 1.6s; color: #ffc07a; }
@keyframes floaty {
  0%, 100% { transform: translateY(0); }
  50% { transform: translateY(-9px); }
}
.hero-pulse {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  opacity: 0.4;
  pointer-events: none;
}

/* ===== 区块通用 ===== */
.section {
  padding: 76px 0;
}
.section-alt {
  background: rgba(255, 255, 255, 0.02);
  border-top: 1px solid rgba(255, 255, 255, 0.04);
  border-bottom: 1px solid rgba(255, 255, 255, 0.04);
}
.sec-head {
  text-align: center;
  max-width: 660px;
  margin: 0 auto 48px;
}
.sec-title {
  font-family: var(--sf-display-font);
  font-size: 32px;
  font-weight: 400;
  letter-spacing: 1.5px;
  color: #f2f4f7;
  margin: 16px 0 12px;
}
.sec-sub {
  color: #8a92a0;
  font-size: 14.5px;
  line-height: 1.8;
}

/* ===== 平台数据 ===== */
.data-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 24px;
  text-align: center;
}
.data-item {
  position: relative;
}
.data-item:not(:last-child)::after {
  content: '';
  position: absolute;
  right: -12px;
  top: 18%;
  bottom: 18%;
  width: 1px;
  background: rgba(255, 255, 255, 0.08);
}
.data-value b {
  font-size: 42px;
  font-weight: 800;
  color: #f2f4f7;
  font-variant-numeric: tabular-nums;
}
.data-value span {
  color: var(--sf-accent);
  font-size: 24px;
  font-weight: 800;
}
.data-label {
  margin-top: 8px;
  color: #7a8494;
  font-size: 13.5px;
}
.data-extra {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
  margin-top: 44px;
}
.data-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 18px 20px;
}
.data-card-title {
  font-size: 14.5px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 8px;
}
.venue-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 22px;
}
.venue-line-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #8a92a0;
  margin-right: 4px;
}
.venue-pill {
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(255, 91, 46, 0.08);
  border: 1px solid rgba(255, 91, 46, 0.2);
  color: #ff8f6f;
  font-size: 12.5px;
}
.live-mark {
  font-style: normal;
  font-size: 10.5px;
  font-weight: 400;
  color: #5ad4bd;
  background: rgba(62, 200, 176, 0.1);
  border: 1px solid rgba(62, 200, 176, 0.3);
  border-radius: 999px;
  padding: 1px 8px;
  margin-left: 8px;
  vertical-align: 1px;
}
.hot-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  padding: 4px;
}
.hot-card {
  position: relative;
  height: 96px;
  border-radius: 10px;
  background: #1d2129 center / cover no-repeat;
  border: 1px solid rgba(255, 255, 255, 0.08);
  overflow: hidden;
  display: flex;
  align-items: flex-end;
}
.hot-card::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(14, 16, 19, 0.05) 30%, rgba(14, 16, 19, 0.88) 100%);
}
.hot-type {
  position: absolute;
  top: 7px;
  left: 8px;
  z-index: 1;
  font-size: 10px;
  color: #ff8f6f;
  background: rgba(20, 22, 26, 0.72);
  border: 1px solid rgba(255, 143, 111, 0.3);
  border-radius: 999px;
  padding: 1px 8px;
}
.hot-meta {
  position: relative;
  z-index: 1;
  padding: 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.hot-meta b {
  font-size: 12.5px;
  color: #f2f4f7;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.6);
}
.hot-meta span {
  font-size: 10.5px;
  color: rgba(220, 226, 235, 0.75);
}

/* ===== 产品能力 ===== */
.feature-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 18px;
}
.feature-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 26px 24px;
  transition: transform 0.2s ease, border-color 0.2s ease;
}
.feature-card:hover {
  transform: translateY(-4px);
  border-color: rgba(255, 91, 46, 0.4);
}
.feature-icon {
  width: 46px;
  height: 46px;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.12);
  margin-bottom: 15px;
}
.feature-title {
  font-size: 17px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 8px;
}
.feature-desc {
  color: #8a92a0;
  font-size: 13.5px;
  line-height: 1.8;
  margin: 0;
}

/* ===== 解决方案 ===== */
.sol-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px;
}
.sol-card {
  position: relative;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 14px;
  padding: 30px 30px;
  overflow: hidden;
}
.sol-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
}
.sol-card.tone-orange::before {
  background: linear-gradient(90deg, #ff5b2e, #ffb86b);
}
.sol-card.tone-blue::before {
  background: linear-gradient(90deg, #2d5f8b, #5b9bd5);
}
.sol-tag {
  font-size: 11px;
  letter-spacing: 2px;
  color: #7a8494;
}
.sol-card.tone-orange .sol-tag { color: #ff8f6f; }
.sol-card.tone-blue .sol-tag { color: #7dabd8; }
.sol-title {
  font-size: 20px;
  font-weight: 700;
  color: #f2f4f7;
  margin: 10px 0 8px;
}
.sol-desc {
  color: #8a92a0;
  font-size: 13.5px;
  margin-bottom: 18px;
}
.sol-points {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.sol-points li {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  font-size: 13.5px;
  color: #aab2bf;
}
.sol-points li svg {
  color: #5ad4bd;
  flex-shrink: 0;
  margin-top: 2px;
}

/* ===== 核心优势 ===== */
.adv-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 18px;
}
.adv-item {
  text-align: center;
  padding: 10px 18px;
}
.adv-icon {
  width: 54px;
  height: 54px;
  margin: 0 auto 16px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.1);
  border: 1px solid rgba(255, 91, 46, 0.25);
}
.adv-title {
  font-size: 17px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 10px;
}
.adv-desc {
  color: #8a92a0;
  font-size: 13px;
  line-height: 1.85;
  margin: 0;
}

/* ===== 实时动态 ===== */
.news-panel {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 8px 22px;
}
.news-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.news-row:last-child {
  border-bottom: none;
}
.news-main {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.news-tag {
  flex-shrink: 0;
  width: 44px;
  text-align: center;
  font-size: 11.5px;
  padding: 3px 0;
  border-radius: 999px;
  border: 1px solid;
}
.news-tag.t-primary { color: #ff8f6f; border-color: rgba(255, 91, 46, 0.4); background: rgba(255, 91, 46, 0.1); }
.news-tag.t-success { color: #5ad4bd; border-color: rgba(62, 200, 176, 0.35); background: rgba(62, 200, 176, 0.09); }
.news-tag.t-info { color: #8fa3c4; border-color: rgba(143, 163, 196, 0.3); background: rgba(143, 163, 196, 0.08); }
.news-tag.t-warning { color: #ffc07a; border-color: rgba(255, 184, 107, 0.35); background: rgba(255, 184, 107, 0.09); }
.news-tag.t-danger { color: #ff8fa8; border-color: rgba(255, 143, 168, 0.35); background: rgba(255, 143, 168, 0.09); }
.news-text {
  font-size: 13.5px;
  color: #aab2bf;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.news-time {
  flex-shrink: 0;
  font-size: 12px;
  color: #565f6e;
}

/* ===== 业务闭环 ===== */
.loop {
  background: linear-gradient(120deg, #171a20, #221812);
  border: 1px solid rgba(255, 255, 255, 0.07);
  border-radius: var(--sf-radius);
  padding: 22px 26px;
}
.loop-head {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--sf-accent);
  margin-bottom: 14px;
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
  padding: 6px 14px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  border-radius: 999px;
  font-size: 12.5px;
  color: #aab2bf;
}
.loop-arrow {
  color: var(--sf-accent);
  flex-shrink: 0;
}

/* ===== 页脚 ===== */
.site-footer {
  border-top: 1px solid rgba(255, 255, 255, 0.06);
  padding: 44px 0 0;
  background: #0b0d10;
}
.footer-inner {
  display: flex;
  justify-content: space-between;
  gap: 40px;
  padding-bottom: 30px;
}
.footer-brand .brand strong {
  font-size: 15px;
  color: #e8eaee;
}
.footer-brand p {
  margin-top: 12px;
  font-size: 12.5px;
  color: #565f6e;
}
.footer-cols {
  display: flex;
  gap: 70px;
}
.footer-col {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.footer-col h4 {
  font-size: 13px;
  color: #8a92a0;
  margin-bottom: 4px;
}
.footer-col a {
  font-size: 13px;
  color: #667080;
  text-decoration: none;
}
.footer-col a:hover {
  color: #ff8f6f;
}
.footer-bottom {
  border-top: 1px solid rgba(255, 255, 255, 0.05);
  padding: 16px 24px;
  font-size: 12px;
  color: #4d5563;
}

/* ===== 回顶 ===== */
.backtop {
  position: fixed;
  right: 26px;
  bottom: 30px;
  width: 42px;
  height: 42px;
  border-radius: 12px;
  border: 1px solid rgba(255, 91, 46, 0.35);
  background: rgba(22, 25, 31, 0.92);
  color: #ff8f6f;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.2s;
  z-index: 60;
}
.backtop:hover {
  transform: translateY(-3px);
}
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.25s;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

/* ===== 滚动渐显 ===== */
.reveal {
  opacity: 0;
  transform: translateY(20px);
  transition: opacity 0.6s ease var(--d, 0s), transform 0.6s ease var(--d, 0s);
}
.reveal.in {
  opacity: 1;
  transform: none;
}
@media (prefers-reduced-motion: reduce) {
  .reveal {
    opacity: 1;
    transform: none;
    transition: none;
  }
}

/* ===== 响应式 ===== */
@media (max-width: 980px) {
  .hero-inner {
    grid-template-columns: 1fr;
    text-align: center;
  }
  .hero-desc {
    margin-inline: auto;
  }
  .hero-cta,
  .hero-trust {
    justify-content: center;
  }
  .topnav {
    display: none;
  }
  .data-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .data-item:nth-child(2)::after {
    display: none;
  }
  .data-extra,
  .feature-grid,
  .sol-grid,
  .adv-grid {
    grid-template-columns: 1fr;
  }
  .hot-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
