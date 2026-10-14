<template>
  <!-- 深蹲循环动画:实体剪影人(胶囊体构成),按关节分组旋转
      角度按腿长解算(大腿90/小腿85),保证下蹲时踝关节不动、脚掌贴地 -->
  <svg viewBox="0 0 400 420" fill="none" xmlns="http://www.w3.org/2000/svg" class="squat-figure">
    <!-- 速度线(呼吸感) -->
    <g stroke="currentColor" stroke-width="4" stroke-linecap="round" class="speed-lines">
      <path d="M128 168 L164 172" />
      <path d="M120 204 L162 208" />
      <path d="M130 240 L166 243" />
    </g>

    <!-- 脚下投影(随下蹲微放大) -->
    <ellipse class="shadow" cx="212" cy="399" rx="58" ry="6" fill="currentColor" opacity="0.12" />

    <g stroke="currentColor" stroke-linecap="round" stroke-linejoin="round">
      <g class="j j-hip">
        <!-- 躯干(带动头部与手臂) -->
        <g class="j j-torso">
          <!-- 远侧手臂(景深) -->
          <g opacity="0.3">
            <g class="j j-arm-far" stroke-width="14">
              <path d="M191 120 L183 148 L184 170" />
            </g>
          </g>
          <path d="M196 214 L196 116" stroke-width="38" />
          <g class="j j-head">
            <circle cx="204" cy="84" r="22" fill="currentColor" stroke="none" />
          </g>
          <g class="j j-arm-near" stroke-width="15">
            <path d="M196 120 L187 150 L190 172" />
          </g>
        </g>

        <!-- 远侧腿(景深) -->
        <g opacity="0.3">
          <g class="j j-thigh-far" stroke-width="20">
            <path d="M191 212 L191 300" />
            <g class="j j-calf-far" stroke-width="15">
              <path d="M191 300 L191 384" />
              <g class="j j-foot-far" stroke-width="12">
                <path d="M191 386 L218 386" />
              </g>
            </g>
          </g>
        </g>

        <!-- 近侧腿 -->
        <g class="j j-thigh-near" stroke-width="22">
          <path d="M196 212 L196 302" />
          <g class="j j-calf-near" stroke-width="17">
            <path d="M196 302 L196 387" />
            <g class="j j-foot-near" stroke-width="13">
              <path d="M195 388 L232 388" />
            </g>
          </g>
        </g>
      </g>
    </g>

    <!-- 地面线 -->
    <path d="M124 397 L348 397" stroke="var(--sf-accent)" stroke-width="4" stroke-linecap="round" />
  </svg>
</template>

<script setup>
// 纯展示组件,动画在 <style> 中以 CSS keyframes 驱动
</script>

<style scoped>
.squat-figure {
  display: block;
}

/* 关节组公共:以 viewBox 坐标定义旋转轴心 */
.j {
  transform-box: view-box;
}

.j-hip {
  transform-origin: 196px 212px;
  animation: sf-hip 2.4s ease-in-out infinite;
}
.j-torso {
  transform-origin: 196px 212px;
  animation: sf-torso 2.4s ease-in-out infinite;
}
.j-head {
  transform-origin: 196px 108px;
  animation: sf-head 2.4s ease-in-out infinite;
}
.j-arm-near {
  transform-origin: 196px 118px;
  animation: sf-arm-near 2.4s ease-in-out infinite;
}
.j-arm-far {
  transform-origin: 191px 118px;
  animation: sf-arm-far 2.4s ease-in-out infinite;
}
.j-thigh-near {
  transform-origin: 196px 212px;
  animation: sf-thigh-near 2.4s ease-in-out infinite;
}
.j-calf-near {
  transform-origin: 196px 302px;
  animation: sf-calf-near 2.4s ease-in-out infinite;
}
.j-foot-near {
  transform-origin: 196px 387px;
  animation: sf-foot-near 2.4s ease-in-out infinite;
}
.j-thigh-far {
  transform-origin: 191px 212px;
  animation: sf-thigh-far 2.4s ease-in-out infinite;
}
.j-calf-far {
  transform-origin: 191px 300px;
  animation: sf-calf-far 2.4s ease-in-out infinite;
}
.j-foot-far {
  transform-origin: 191px 384px;
  animation: sf-foot-far 2.4s ease-in-out infinite;
}

.speed-lines {
  animation: sf-speed 2.4s ease-in-out infinite;
}

.shadow {
  transform-box: fill-box;
  transform-origin: center;
  animation: sf-shadow 2.4s ease-in-out infinite;
}

/* 节奏:站直(0-10%) → 下蹲(45-55%保持底部) → 起身(90-100%) */
@keyframes sf-hip {
  0%, 10% { transform: translate(0px, 0px); }
  45%, 55% { transform: translate(-6px, 40px); }
  90%, 100% { transform: translate(0px, 0px); }
}
@keyframes sf-torso {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(30deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-head {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-20deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-arm-near {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-100deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-arm-far {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-92deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-thigh-near {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-40.6deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-calf-near {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(78.9deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-foot-near {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-38.3deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-thigh-far {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-36deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-calf-far {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(74deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-foot-far {
  0%, 10% { transform: rotate(0deg); }
  45%, 55% { transform: rotate(-38deg); }
  90%, 100% { transform: rotate(0deg); }
}
@keyframes sf-speed {
  0%, 10%, 90%, 100% { opacity: 0.15; }
  45%, 55% { opacity: 0.4; }
}
@keyframes sf-shadow {
  0%, 10%, 90%, 100% { transform: scaleX(1); }
  45%, 55% { transform: scaleX(1.14); }
}

@media (prefers-reduced-motion: reduce) {
  .j-hip, .j-torso, .j-head, .j-arm-near, .j-arm-far,
  .j-thigh-near, .j-calf-near, .j-foot-near,
  .j-thigh-far, .j-calf-far, .j-foot-far, .speed-lines, .shadow {
    animation: none;
  }
}
</style>
