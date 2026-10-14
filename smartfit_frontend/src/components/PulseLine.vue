<template>
  <!-- 心率脉搏线:暗色底线 + 流动的亮色脉冲段(P-QRS-T 三拍波形)
      脉冲用 SMIL animate 驱动,兼容性最稳 -->
  <svg viewBox="0 0 568 64" fill="none" xmlns="http://www.w3.org/2000/svg" class="pulse-line">
    <path
      class="pulse-base"
      d="M0 34 h36 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h59 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h59 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h23"
    />
    <path
      class="pulse-flow"
      d="M0 34 h36 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h59 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h59 q6 -8 12 0 h30 l6 4 l12 -30 l12 48 l6 -22 h36 q8 -10 16 0 h23"
    >
      <animate
        attributeName="stroke-dashoffset"
        from="1100"
        to="0"
        dur="2.8s"
        repeatCount="indefinite"
      />
    </path>
  </svg>
</template>

<style scoped>
.pulse-line {
  width: 100%;
  aspect-ratio: 568 / 64;
  display: block;
}

.pulse-base {
  stroke: var(--sf-accent);
  stroke-width: 2;
  opacity: 0.22;
}

.pulse-flow {
  stroke: var(--sf-accent);
  stroke-width: 2.5;
  stroke-linecap: round;
  stroke-dasharray: 100 1000;
  filter: drop-shadow(0 0 5px rgba(255, 91, 46, 0.65));
}

@media (prefers-reduced-motion: reduce) {
  .pulse-flow {
    display: none;
  }
}
</style>
