<script setup>
import { ref, shallowRef, watch, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'

const props = defineProps({
  option: { type: Object, required: true },
  height: { type: String, default: '300px' },
})

const el = ref(null)
const chart = shallowRef(null)
let ro = null

function render() {
  if (!chart.value || !props.option) return
  chart.value.setOption(props.option, true)
}

function resize() {
  chart.value?.resize()
}

// 标签页在后台完成挂载时RO不投递,切回前台补一次
function onVisible() {
  if (!document.hidden) resize()
}

onMounted(() => {
  if (!el.value) return
  chart.value = echarts.init(el.value)
  render()
  ro = new ResizeObserver(resize)
  ro.observe(el.value)
  // 布局晚定型(路由过渡/样式注入竞态)时容器尺寸不变,RO不触发,定时兜底
  setTimeout(resize, 300)
  setTimeout(resize, 900)
  window.addEventListener('resize', resize)
  document.addEventListener('visibilitychange', onVisible)
})

watch(() => props.option, render, { deep: true })

onBeforeUnmount(() => {
  ro?.disconnect()
  window.removeEventListener('resize', resize)
  document.removeEventListener('visibilitychange', onVisible)
  chart.value?.dispose()
  chart.value = null
})
</script>

<template>
  <div ref="el" class="base-chart" :style="{ height }"></div>
</template>

<style scoped>
.base-chart {
  width: 100%;
}
</style>
