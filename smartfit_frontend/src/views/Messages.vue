<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  BadgeCheck,
  BellRing,
  CalendarClock,
  CheckCheck,
  Info,
  ShieldAlert,
  Trash2,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { deleteNotification, getNotifications, markAllRead, markRead } from '@/api/notification'

const typeTabs = [
  { value: '', label: '全部' },
  { value: 'AUDIT', label: '审核结果' },
  { value: 'REMIND', label: '课前提醒' },
  { value: 'CREDIT', label: '信用变动' },
  { value: 'SYSTEM', label: '系统' },
]
const typeMeta = {
  AUDIT: { label: '审核', icon: BadgeCheck, cls: 't-audit' },
  REMIND: { label: '提醒', icon: CalendarClock, cls: 't-remind' },
  CREDIT: { label: '信用', icon: ShieldAlert, cls: 't-credit' },
  SUSPEND: { label: '停课', icon: BellRing, cls: 't-suspend' },
  SYSTEM: { label: '系统', icon: Info, cls: 't-system' },
}

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = ref({ page: 1, size: 15, type: '' })

async function load() {
  loading.value = true
  try {
    const data = await getNotifications({
      page: query.value.page,
      size: query.value.size,
      type: query.value.type || undefined,
    })
    list.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function setTab(v) {
  query.value.type = v
  query.value.page = 1
  load()
}

async function onTap(item) {
  if (item.isRead === 0) {
    await markRead(item.id)
    item.isRead = 1
  }
}

async function onReadAll() {
  await markAllRead()
  ElMessage.success('已全部标记为已读')
  await load()
}

async function onDelete(item, ev) {
  ev.stopPropagation()
  await deleteNotification(item.id)
  ElMessage.success('已删除')
  await load()
}

function fmt(dt) {
  return dt ? dt.slice(0, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="messages-page">
    <PageHeader dark title="消息通知" subtitle="审核结果、课前提醒与系统通知统一收口">
      <el-button type="primary" plain size="small" @click="onReadAll">
        <CheckCheck :size="13" style="margin-right: 4px" />全部已读
      </el-button>
    </PageHeader>

    <div class="type-tabs">
      <button
        v-for="t in typeTabs"
        :key="t.value"
        class="type-tab"
        :class="{ active: query.type === t.value }"
        type="button"
        @click="setTab(t.value)"
      >
        {{ t.label }}
      </button>
    </div>

    <div v-loading="loading" class="msg-list">
      <div v-if="!list.length && !loading" class="empty">暂无消息</div>

      <div
        v-for="n in list"
        :key="n.id"
        class="msg-item"
        :class="{ unread: n.isRead === 0 }"
        @click="onTap(n)"
      >
        <span class="msg-icon" :class="typeMeta[n.type]?.cls || 't-system'">
          <component :is="typeMeta[n.type]?.icon || Info" :size="16" :stroke-width="1.9" />
        </span>
        <div class="msg-main">
          <div class="msg-head">
            <b>{{ n.title }}</b>
            <em v-if="n.aggCount > 1" class="agg-badge">{{ n.aggCount }} 条未读合并</em>
            <span class="msg-tag" :class="typeMeta[n.type]?.cls || 't-system'">{{ typeMeta[n.type]?.label || n.type }}</span>
            <i v-if="n.isRead === 0" class="unread-dot" />
          </div>
          <p class="msg-content">{{ n.content }}</p>
        </div>
        <div class="msg-side">
          <span class="msg-time">{{ fmt(n.createdAt) }}</span>
          <button class="msg-del" type="button" title="删除" @click="onDelete(n, $event)">
            <Trash2 :size="13" :stroke-width="1.9" />
          </button>
        </div>
      </div>

      <el-pagination
        v-if="total > query.size"
        v-model:current-page="query.page"
        :page-size="query.size"
        :total="total"
        layout="prev, pager, next"
        class="pager"
        @current-change="load"
      />
    </div>
  </div>
</template>

<style scoped>
.messages-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.type-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.type-tab {
  padding: 6px 16px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.type-tab.active {
  background: var(--sf-accent);
  border-color: var(--sf-accent);
  color: #fff;
}

.msg-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 140px;
}

.msg-item {
  display: flex;
  align-items: flex-start;
  gap: 13px;
  padding: 14px 16px;
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  cursor: pointer;
  transition: border-color 0.15s;
}
.msg-item:hover {
  border-color: rgba(255, 91, 46, 0.35);
}
.msg-item.unread {
  background: #191d25;
  border-left: 3px solid var(--sf-accent);
}

.msg-icon {
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.msg-icon.t-audit { color: #ff8f6f; background: rgba(255, 91, 46, 0.12); }
.msg-icon.t-remind { color: #7dabd8; background: rgba(91, 155, 213, 0.12); }
.msg-icon.t-credit { color: #5ad4bd; background: rgba(62, 200, 176, 0.11); }
.msg-icon.t-suspend { color: #ffc07a; background: rgba(255, 184, 107, 0.11); }
.msg-icon.t-system { color: #8fa3c4; background: rgba(143, 163, 196, 0.1); }

.msg-main {
  flex: 1;
  min-width: 0;
}
.msg-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.msg-head b {
  font-size: 14px;
  color: #e8eaee;
}
.msg-tag {
  font-size: 10.5px;
  padding: 1px 8px;
  border-radius: 999px;
  border: 1px solid;
}
.agg-badge {
  font-style: normal;
  font-size: 10.5px;
  color: #ffc07a;
  background: rgba(255, 184, 107, 0.1);
  border: 1px solid rgba(255, 184, 107, 0.35);
  border-radius: 999px;
  padding: 1px 8px;
}
.msg-tag.t-audit { color: #ff8f6f; border-color: rgba(255, 91, 46, 0.4); }
.msg-tag.t-remind { color: #7dabd8; border-color: rgba(91, 155, 213, 0.4); }
.msg-tag.t-credit { color: #5ad4bd; border-color: rgba(62, 200, 176, 0.4); }
.msg-tag.t-suspend { color: #ffc07a; border-color: rgba(255, 184, 107, 0.4); }
.msg-tag.t-system { color: #8fa3c4; border-color: rgba(143, 163, 196, 0.35); }

.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--sf-accent);
}

.msg-content {
  margin: 5px 0 0;
  font-size: 12.5px;
  color: #8a92a0;
  line-height: 1.7;
}

.msg-time {
  flex-shrink: 0;
  font-size: 11.5px;
  color: #565f6e;
  margin-top: 2px;
}

.msg-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  flex-shrink: 0;
}

.msg-del {
  border: none;
  background: none;
  color: #565f6e;
  cursor: pointer;
  padding: 3px;
  border-radius: 6px;
  display: flex;
  transition: all 0.15s;
}
.msg-del:hover {
  color: #ff7d59;
  background: rgba(255, 91, 46, 0.1);
}

.empty {
  text-align: center;
  color: #667080;
  padding: 48px 0;
  font-size: 13.5px;
}

.pager {
  margin-top: 8px;
  justify-content: flex-end;
}
</style>
