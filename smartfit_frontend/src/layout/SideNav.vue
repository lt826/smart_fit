<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChevronLeft, Dumbbell } from 'lucide-vue-next'
import { menuGroupsForRole } from '@/config/menu'
import { useUserStore } from '@/stores/user'

defineProps({ collapsed: { type: Boolean, default: false } })
const emit = defineEmits(['toggle'])

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const groups = computed(() => menuGroupsForRole(userStore.userInfo?.role || 'member'))

function isActive(path) {
  return route.path === path
}
</script>

<template>
  <aside class="sidenav" :class="{ collapsed }">
    <button class="brand" type="button" title="返回首页" @click="router.push('/')">
      <div class="brand-mark">
        <Dumbbell :size="20" :stroke-width="2.2" />
      </div>
      <div class="brand-text">
        <strong>智练健身</strong>
        <span>SMARTFIT GYM</span>
      </div>
    </button>

    <nav class="nav">
      <div v-for="group in groups" :key="group.label" class="nav-group">
        <div class="nav-group-label">{{ group.label }}</div>
        <RouterLink
          v-for="item in group.items"
          :key="item.path"
          :to="item.path"
          class="nav-item"
          :class="{ active: isActive(item.path) }"
        >
          <component :is="item.icon" class="nav-icon" :size="18" :stroke-width="1.9" />
          <span class="nav-label">{{ item.title }}</span>
        </RouterLink>
      </div>
    </nav>

    <div class="nav-footer">
      <button class="collapse-btn" :title="collapsed ? '展开菜单' : '收起菜单'" @click="emit('toggle')">
        <ChevronLeft :size="16" :stroke-width="2" class="collapse-icon" />
      </button>
      <span class="version">SMARTFIT GYM · v0.1</span>
    </div>
  </aside>
</template>

<style scoped>
.sidenav {
  width: 224px;
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--sf-side-bg);
  transition: width 0.2s ease;
  flex-shrink: 0;
}

.sidenav.collapsed {
  width: 68px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 18px 16px;
  width: 100%;
  border: none;
  background: none;
  cursor: pointer;
  text-align: left;
  font-family: inherit;
  overflow: hidden;
  white-space: nowrap;
  transition: opacity 0.15s;
}
.brand:hover {
  opacity: 0.85;
}

.brand-mark {
  width: 34px;
  height: 34px;
  flex-shrink: 0;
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
  color: #fff;
  font-size: 15px;
  letter-spacing: 1px;
}

.brand-text span {
  color: #7a8090;
  font-size: 10px;
  letter-spacing: 2.5px;
  margin-top: 2px;
}

.nav {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 4px 12px 12px;
  scrollbar-width: none;
}

.nav::-webkit-scrollbar {
  display: none;
}

.nav-group {
  margin-top: 14px;
}

.nav-group-label {
  font-size: 11px;
  color: #5d6470;
  letter-spacing: 2px;
  padding: 0 10px 6px;
  white-space: nowrap;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 38px;
  padding: 0 10px;
  margin-bottom: 2px;
  border-radius: 8px;
  color: #a6adb8;
  transition: background 0.15s, color 0.15s;
  white-space: nowrap;
}

.nav-item:hover {
  background: var(--sf-side-hover);
  color: #e7e9ee;
}

.nav-item.active {
  background: rgba(255, 91, 46, 0.14);
  color: #fff;
}

.nav-item.active::before {
  content: '';
  position: absolute;
  left: -12px;
  top: 8px;
  bottom: 8px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--sf-accent);
}

.nav-icon {
  flex-shrink: 0;
}

.nav-label {
  font-size: 13.5px;
}

.collapsed .nav-label,
.collapsed .nav-group-label,
.collapsed .brand-text,
.collapsed .version {
  display: none;
}

.collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.collapsed .nav-group-label {
  height: 8px;
  padding: 0;
}

.nav-footer {
  padding: 12px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}

.collapse-btn {
  width: 30px;
  height: 30px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: #7a8090;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.collapse-btn:hover {
  background: var(--sf-side-hover);
  color: #e7e9ee;
}

.collapsed .collapse-btn {
  align-self: center;
}

.collapsed .collapse-icon {
  transform: rotate(180deg);
}

.version {
  font-size: 11px;
  color: #4d535e;
  padding-left: 4px;
  white-space: nowrap;
}
</style>
