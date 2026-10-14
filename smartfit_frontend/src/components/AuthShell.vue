<script setup>
// 登录/注册共用品牌壳:左侧品牌标语+人物插画(窄屏隐藏),右侧健身房实景+暗遮罩表单区
import { useRouter } from 'vue-router'
import PulseLine from '@/components/PulseLine.vue'
import SquatFigure from '@/components/SquatFigure.vue'
import gymBg from '@/assets/gym-bg.jpg'

const router = useRouter()
function goHome() {
  router.push('/')
}
</script>

<template>
  <div class="auth-shell">
    <aside class="auth-brand">
      <div class="auth-brand-inner">
        <button class="brand-row" type="button" title="返回首页" @click="goHome">
          <div class="brand-mark">
            <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="#fff" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M6.5 6.5h11M4 9.5v5M20 9.5v5M6.5 17.5h11M2 12h2M20 12h2" />
            </svg>
          </div>
          <div class="brand-text">
            <strong>智练健身</strong>
            <span>SMARTFIT GYM</span>
          </div>
        </button>

        <div class="slogan">
          <h1>智练，<br />不止于练</h1>
          <p class="slogan-sub">团课 · 私教 · 场地｜从预约到评价，全流程在线</p>
        </div>

        <!-- 演示用模拟数据,统计模块完成后替换为真实接口数据 -->
        <div class="stats">
          <div class="stat"><b>1,200+</b><span>教练入驻</span></div>
          <div class="stat"><b>4.9</b><span>平均评分</span></div>
          <div class="stat"><b>98%</b><span>好评率</span></div>
        </div>

        <PulseLine class="pulse" />

        <SquatFigure class="figure" />
      </div>
    </aside>

    <main class="auth-form-area" :style="{ backgroundImage: `url(${gymBg})` }">
      <div class="form-slot">
        <slot />
      </div>
    </main>
  </div>
</template>

<style scoped>
.auth-shell {
  height: 100%;
  display: flex;
}

.auth-brand {
  position: relative;
  width: 46%;
  min-width: 420px;
  background: var(--sf-ink);
  color: #fff;
  overflow: hidden;
}

.auth-brand-inner {
  height: 100%;
  display: flex;
  flex-direction: column;
  padding: 38px 52px 0;
}

.brand-row {
  display: flex;
  align-items: center;
  gap: 10px;
  border: none;
  background: none;
  padding: 0;
  cursor: pointer;
  text-align: left;
  transition: opacity 0.15s;
}
.brand-row:hover {
  opacity: 0.85;
}

.brand-mark {
  width: 34px;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 9px;
  background: var(--sf-accent);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.brand-text strong {
  font-size: 15px;
  letter-spacing: 1px;
}

.brand-text span {
  font-size: 10px;
  letter-spacing: 2.5px;
  color: #7a8090;
  margin-top: 2px;
}

.slogan {
  margin-top: 28px;
}

.slogan h1 {
  font-family: var(--sf-display-font);
  font-size: 52px;
  line-height: 1.3;
  font-weight: 400;
  letter-spacing: 4px;
}

.slogan-sub {
  margin-top: 12px;
  font-size: 13.5px;
  letter-spacing: 1px;
  color: #8a919d;
}

.stats {
  margin-top: 14px;
  display: flex;
  align-items: baseline;
  flex-shrink: 0;
}

.stat {
  display: flex;
  align-items: baseline;
  gap: 7px;
}

.stat + .stat {
  margin-left: 24px;
  padding-left: 24px;
  border-left: 1px solid rgba(255, 255, 255, 0.1);
}

.stat b {
  font-family: var(--sf-display-font);
  font-size: 21px;
  font-weight: 400;
  color: var(--sf-accent);
  letter-spacing: 0.5px;
}

.stat span {
  font-size: 12px;
  color: #8a919d;
}

.pulse {
  margin-top: 16px;
  flex-shrink: 0;
}

.figure {
  width: min(310px, 72%);
  margin: auto auto 22px;
  flex-shrink: 0;
  color: rgba(255, 255, 255, 0.88);
}

.auth-form-area {
  position: relative;
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: #14161a;
  background-size: cover;
  background-position: center;
  overflow-y: auto;
}
/* 暗色遮罩压低图片存在感,保证表单可读;调透明度改这里的 alpha */
.auth-form-area::before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(14, 16, 19, 0.88), rgba(14, 16, 19, 0.8));
}
.form-slot {
  position: relative;
  z-index: 1;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
}

@media (max-width: 900px) {
  .auth-brand {
    display: none;
  }
}
</style>
