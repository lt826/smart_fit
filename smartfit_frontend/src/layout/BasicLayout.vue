<script setup>
import { onMounted, ref } from 'vue'
import SideNav from './SideNav.vue'
import AppHeader from './AppHeader.vue'
import { useUserStore } from '@/stores/user'

const COLLAPSE_KEY = 'sf_sidebar_collapsed_v2'
const collapsed = ref(localStorage.getItem(COLLAPSE_KEY) === '1')
const userStore = useUserStore()

function toggle() {
  collapsed.value = !collapsed.value
  localStorage.setItem(COLLAPSE_KEY, collapsed.value ? '1' : '0')
}

// 整页刷新后store重建:有token但无用户信息时统一补拉,供侧边栏/顶栏/页面共用
onMounted(async () => {
  // 仅窄屏(平板以下)自动折叠,桌面宽度不打扰
  if (window.innerWidth < 768 && !collapsed.value) {
    collapsed.value = true
    localStorage.setItem(COLLAPSE_KEY, '1')
  }
  if (userStore.token && !userStore.userInfo) {
    await userStore.fetchUserInfo().catch(() => {})
  }
})
</script>

<template>
  <div class="app-shell">
    <SideNav :collapsed="collapsed" @toggle="toggle" />
    <div class="app-body">
      <AppHeader />
      <main class="app-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  height: 100%;
  display: flex;
}

.app-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.app-main {
  flex: 1;
  overflow-y: auto;
  padding: 20px 22px;
}
</style>
