<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, ChevronDown, LogOut, UserRound } from 'lucide-vue-next'
import { getUnreadCount } from '@/api/notification'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const user = computed(() => userStore.userInfo)
const roleText = { admin: '管理员', coach: '教练', member: '会员' }

/* 未读数:挂载即拉取,之后每30秒轮询;进入消息页返回后立即刷新 */
const unread = ref(0)
let pollTimer = null

async function refreshUnread() {
  try {
    const data = await getUnreadCount()
    unread.value = data.count ?? 0
  } catch {
    /* 未登录等场景静默 */
  }
}

onMounted(() => {
  refreshUnread()
  pollTimer = setInterval(refreshUnread, 30_000)
})
onBeforeUnmount(() => clearInterval(pollTimer))

async function handleCommand(command) {
  if (command === 'profile') {
    router.push('/profile')
  } else if (command === 'logout') {
    await userStore.logout()
    router.push('/login')
  }
}

function goMessages() {
  router.push('/messages')
  // 从消息页返回时刷新角标
  setTimeout(refreshUnread, 1500)
}
</script>

<template>
  <header class="app-header">
    <div class="crumb">
      <span v-if="route.meta.group" class="crumb-group">{{ route.meta.group }}</span>
      <span v-if="route.meta.group" class="crumb-sep">/</span>
      <span class="crumb-title">{{ route.meta.title }}</span>
    </div>

    <div class="actions">
      <button class="icon-btn" title="消息通知" @click="goMessages">
        <Bell :size="18" :stroke-width="1.9" />
        <i v-if="unread > 0" class="dot">
          <em v-if="unread > 99">99+</em>
          <em v-else>{{ unread }}</em>
        </i>
      </button>

      <el-dropdown trigger="click" @command="handleCommand">
        <div class="user-chip">
          <img v-if="user?.avatar" :src="user.avatar" class="avatar-img" alt="" />
          <span v-else class="avatar">{{ (user?.nickname || '用')[0] }}</span>
          <span class="user-meta">
            <b>{{ user?.nickname || '用户' }}</b>
            <i>{{ roleText[user?.role] || '游客' }}</i>
          </span>
          <ChevronDown :size="14" class="chev" />
        </div>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="profile">
              <UserRound :size="14" style="margin-right: 6px" />个人中心
            </el-dropdown-item>
            <el-dropdown-item command="logout" divided>
              <LogOut :size="14" style="margin-right: 6px" />退出登录
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<style scoped>
.app-header {
  height: 58px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  background: #14161a;
  border-bottom: 1px solid rgba(255, 255, 255, 0.07);
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.crumb-group {
  color: #7a8494;
}

.crumb-sep {
  color: rgba(255, 255, 255, 0.18);
}

.crumb-title {
  color: #e8eaee;
  font-weight: 600;
}

.actions {
  display: flex;
  align-items: center;
  gap: 14px;
}

.icon-btn {
  position: relative;
  width: 34px;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: #8a92a0;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.icon-btn:hover {
  background: rgba(255, 255, 255, 0.07);
  color: #e8eaee;
}

.dot {
  position: absolute;
  top: 3px;
  right: 1px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--sf-accent);
  border: 1.5px solid #14161a;
  display: flex;
  align-items: center;
  justify-content: center;
}
.dot em {
  font-style: normal;
  font-size: 9.5px;
  font-weight: 700;
  color: #fff;
  line-height: 1;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 5px 10px 5px 5px;
  border-radius: 10px;
  cursor: pointer;
  outline: none;
  transition: background 0.15s;
}

.user-chip:hover {
  background: rgba(255, 255, 255, 0.07);
}

.avatar {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: rgba(255, 91, 46, 0.16);
  color: #ff8f6f;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  flex-shrink: 0;
}

.avatar-img {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  object-fit: cover;
  flex-shrink: 0;
}

.user-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.user-meta b {
  font-size: 13px;
  color: #e8eaee;
}

.user-meta i {
  font-style: normal;
  font-size: 11px;
  color: #7a8494;
}

.chev {
  color: #7a8494;
}
</style>
