<script setup>
import { useRouter } from 'vue-router'
import { useRoute } from 'vue-router'
import { Boxes } from 'lucide-vue-next'

const route = useRoute()
const router = useRouter()
</script>

<template>
  <div class="placeholder-page">
    <div class="placeholder-icon">
      <Boxes :size="30" :stroke-width="1.5" />
    </div>
    <h2 class="placeholder-title">{{ route.meta.title }}</h2>
    <p class="placeholder-text">该功能模块正在建设中，将随预约闭环开发逐个开放。</p>
    <el-button plain @click="router.push('/home')">返回工作台</el-button>
  </div>
</template>

<style scoped>
.placeholder-page {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  text-align: center;
  padding-bottom: 8vh;
}

.placeholder-icon {
  width: 68px;
  height: 68px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px dashed #d6dae0;
  border-radius: 20px;
  color: var(--sf-text-3);
  margin-bottom: 6px;
}

.placeholder-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--sf-ink);
}

.placeholder-text {
  font-size: 13px;
  color: var(--sf-text-3);
  margin-bottom: 10px;
}
</style>
