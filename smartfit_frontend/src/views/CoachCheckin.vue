<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CheckCircle2, ScanLine, UserX } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { checkinByCode, checkinById, getPendingCheckins, getRoster } from '@/api/booking'

const loading = ref(false)
const list = ref([])
const code = ref('')
const submitting = ref(false)
const lastResult = ref(null)

/* ===== 名单弹窗 ===== */
const rosterVisible = ref(false)
const rosterLoading = ref(false)
const roster = ref(null)

async function load() {
  loading.value = true
  try {
    list.value = await getPendingCheckins()
  } finally {
    loading.value = false
  }
}

/** 按场次分组待核销列表 */
const groups = computed(() => {
  const map = new Map()
  for (const c of list.value) {
    if (!map.has(c.slotId)) {
      map.set(c.slotId, { slotId: c.slotId, resourceName: c.resourceName, slotTime: c.slotTime, items: [] })
    }
    map.get(c.slotId).items.push(c)
  }
  return [...map.values()]
})

async function submitCode() {
  if (!/^\d{6}$/.test(code.value)) {
    ElMessage.warning('请输入6位签到码')
    return
  }
  submitting.value = true
  try {
    lastResult.value = await checkinByCode(code.value)
    ElMessage.success(`核销成功：${lastResult.value.memberName}`)
    code.value = ''
    await load()
  } finally {
    submitting.value = false
  }
}

async function confirmOne(item) {
  lastResult.value = await checkinById(item.bookingId)
  ElMessage.success(`核销成功：${item.memberName}`)
  await load()
}

async function openRoster(g) {
  rosterVisible.value = true
  rosterLoading.value = true
  roster.value = null
  try {
    roster.value = await getRoster(g.slotId)
  } finally {
    rosterLoading.value = false
  }
}

function fmt(dt) {
  return dt ? dt.slice(5, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="checkin-page">
    <PageHeader dark title="签到核销" subtitle="输入会员的6位签到码完成到店核销" />

    <!-- 输码区 -->
    <div class="code-panel">
      <div class="code-box">
        <ScanLine :size="22" :stroke-width="1.8" class="code-icon" />
        <input
          v-model="code"
          class="code-input"
          maxlength="6"
          placeholder="输入 6 位签到码"
          inputmode="numeric"
          @keyup.enter="submitCode"
        />
        <el-button type="primary" :loading="submitting" @click="submitCode">核 销</el-button>
      </div>

      <!-- 核销结果卡片 -->
      <transition name="pop">
        <div v-if="lastResult" class="result-card">
          <CheckCircle2 :size="20" :stroke-width="2" />
          <div class="r-main">
            <b>{{ lastResult.memberName }}</b>
            <span>{{ lastResult.resourceName }} · {{ fmt(lastResult.slotTime) }}</span>
          </div>
          <span class="r-time">核销于 {{ fmt(lastResult.checkinTime) }}</span>
        </div>
      </transition>
    </div>

    <!-- 待核销列表(按场次分组) -->
    <div class="list-card">
      <div class="list-head">已开始待核销（{{ list.length }} 人）</div>
      <div v-loading="loading">
        <div v-if="!list.length && !loading" class="empty">暂无待核销的预约</div>
        <div v-for="g in groups" :key="g.slotId" class="group">
          <div class="group-head">
            <b>{{ g.resourceName }}</b>
            <span>{{ fmt(g.slotTime) }} 开课 · {{ g.items.length }} 人待核销</span>
            <el-button size="small" type="primary" plain @click="openRoster(g)">到场名单</el-button>
          </div>
          <div v-for="c in g.items" :key="c.bookingId" class="row">
            <div class="row-main">
              <b>{{ c.memberName }}</b>
              <span>单号 {{ c.bookingNo }}</span>
            </div>
            <el-button type="primary" size="small" plain @click="confirmOne(c)">确认到店</el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 场次名单弹窗:已核销 / 未到 -->
    <el-dialog v-model="rosterVisible" title="到场名单" width="480px" align-center>
      <div v-loading="rosterLoading" class="roster-box">
        <template v-if="roster">
          <div class="roster-sec ok">
            <div class="roster-title">
              <CheckCircle2 :size="14" /> 已核销（{{ roster.checked.length }}）
            </div>
            <div v-if="!roster.checked.length" class="roster-empty">暂无核销记录</div>
            <div v-for="r in roster.checked" :key="r.bookingId" class="roster-row">
              <b>{{ r.memberName }}</b>
              <span>{{ fmt(r.checkinTime) }} 核销</span>
            </div>
          </div>
          <div class="roster-sec miss">
            <div class="roster-title">
              <UserX :size="14" /> 未到（{{ roster.absent.length }}）
            </div>
            <div v-if="!roster.absent.length" class="roster-empty">无缺勤，全勤！</div>
            <div v-for="r in roster.absent" :key="r.bookingId" class="roster-row">
              <b>{{ r.memberName }}</b>
              <el-tag :type="r.noshow ? 'danger' : 'info'" size="small" effect="dark" round>
                {{ r.noshow ? '已判爽约' : '未核销' }}
              </el-tag>
            </div>
          </div>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.checkin-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.code-panel {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 22px;
  margin-bottom: 14px;
}
.code-box {
  display: flex;
  align-items: center;
  gap: 12px;
}
.code-icon {
  color: #ff8f6f;
}
.code-input {
  flex: 1;
  height: 44px;
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 10px;
  color: #f2f4f7;
  font-size: 20px;
  letter-spacing: 8px;
  text-align: center;
  outline: none;
}
.code-input:focus {
  border-color: var(--sf-accent);
}
.code-input::placeholder {
  font-size: 13px;
  letter-spacing: 1px;
  color: #565f6e;
}

.result-card {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 13px 16px;
  border-radius: 10px;
  background: rgba(62, 200, 176, 0.1);
  border: 1px solid rgba(62, 200, 176, 0.35);
  color: #5ad4bd;
}
.r-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.r-main b {
  color: #e8eaee;
  font-size: 14px;
}
.r-main span {
  font-size: 12px;
  color: #8a92a0;
}
.r-time {
  font-size: 11.5px;
  color: #5ad4bd;
}
.pop-enter-active { transition: all 0.35s ease; }
.pop-enter-from { opacity: 0; transform: translateY(-8px); }

.list-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 20px;
}
.list-head {
  font-size: 14px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 8px;
}
.group {
  border: 1px solid rgba(255, 255, 255, 0.05);
  border-radius: 10px;
  padding: 4px 12px;
  margin-bottom: 10px;
}
.group-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 0;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.group-head b {
  color: #f2f4f7;
  font-size: 13.5px;
}
.group-head span {
  flex: 1;
  font-size: 12px;
  color: #7a8494;
}
.row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 10px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.row:last-child { border-bottom: none; }
.row-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.row-main b { color: #e8eaee; font-size: 13.5px; }
.row-main span { font-size: 11.5px; color: #4d5563; }
.empty {
  text-align: center;
  color: #667080;
  padding: 30px 0;
  font-size: 13px;
}

/* ===== 名单弹窗 ===== */
:deep(.el-dialog) {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.08);
}
:deep(.el-dialog__title),
:deep(.el-dialog__footer .el-button) {
  color: #f2f4f7;
}
.roster-box {
  min-height: 160px;
}
.roster-sec {
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 12px;
}
.roster-sec.ok {
  background: rgba(62, 200, 176, 0.08);
  border: 1px solid rgba(62, 200, 176, 0.25);
}
.roster-sec.miss {
  background: rgba(255, 91, 46, 0.07);
  border: 1px solid rgba(255, 91, 46, 0.22);
}
.roster-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 8px;
}
.roster-sec.ok .roster-title { color: #5ad4bd; }
.roster-sec.miss .roster-title { color: #ff8f6f; }
.roster-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.roster-row:last-child { border-bottom: none; }
.roster-row b {
  color: #e8eaee;
  font-size: 13.5px;
}
.roster-row span {
  font-size: 11.5px;
  color: #7a8494;
}
.roster-empty {
  text-align: center;
  font-size: 12.5px;
  color: #667080;
  padding: 10px 0;
}
</style>
