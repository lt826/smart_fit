<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Bot,
  ClipboardList,
  Minus,
  Plus,
  Send,
  Sparkles,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { askRag, generatePlan, searchTest } from '@/api/rag'
import { useUserStore } from '@/stores/user'
import { useQaStore } from '@/stores/qa'

const userStore = useUserStore()
const qaStore = useQaStore()
const isAdmin = userStore.userInfo?.role === 'admin'
const isVip = userStore.userInfo?.level === 1 && userStore.userInfo?.role === 'member'

const activeTab = ref('qa')

/* ===== 问答(会话存qaStore:切页保留,退出登录归档到历史) ===== */
const messages = computed(() => qaStore.displayMessages)
const input = ref('')
const asking = ref(false)
const chatBox = ref()

const suggestions = [
  { icon: 'clock', text: '预约后多久不支付会取消？' },
  { icon: 'flame', text: '动感单车消耗多少千卡？' },
  { icon: 'muscle', text: '新手每周练几次合适？' },
  { icon: 'crown', text: 'VIP会员有什么权益？' },
]

async function ask(question) {
  const q = (question || input.value).trim()
  if (!q || asking.value) return
  if (qaStore.viewingId) {
    ElMessage.info('正在查看历史对话，点击「返回当前对话」后可继续提问')
    return
  }
  input.value = ''
  asking.value = true
  qaStore.push({ role: 'user', text: q })
  await scrollBottom()

  try {
    const d = await askRag(q)
    qaStore.push({ role: 'ai', text: d.answer, refused: d.isRefused })
  } catch {
    qaStore.push({ role: 'ai', text: '服务暂时不可用，请稍后重试', refused: true })
  } finally {
    asking.value = false
    await scrollBottom()
  }
}

async function scrollBottom() {
  await nextTick()
  chatBox.value?.scrollTo({ top: chatBox.value.scrollHeight, behavior: 'smooth' })
}

/* ===== AI健身计划 ===== */
const planGoal = ref('减脂')
const planDays = ref(3)
const planLoading = ref(false)
const planResult = ref(null)

const goals = [
  { value: '减脂', desc: '降低体脂·有氧为主', gradient: 'linear-gradient(135deg, #ff5b2e, #ff8f6f)' },
  { value: '增肌', desc: '增加肌肉·力量为主', gradient: 'linear-gradient(135deg, #5b9bd5, #7dabd8)' },
  { value: '塑形', desc: '线条优化·综合训练', gradient: 'linear-gradient(135deg, #3ec8b0, #5ad4bd)' },
  { value: '体态改善', desc: '矫正体态·功能训练', gradient: 'linear-gradient(135deg, #a78bfa, #c4a8f5)' },
]

function changeDay(delta) {
  const v = planDays.value + delta
  if (v >= 2 && v <= 6) planDays.value = v
}

async function genPlan() {
  planLoading.value = true
  planResult.value = null
  try {
    const d = await generatePlan(planGoal.value, planDays.value)
    planResult.value = d.plan
  } finally {
    planLoading.value = false
  }
}

/** 简易Markdown渲染: 加粗/标题/列表/分隔线 */
const renderedPlan = computed(() => {
  if (!planResult.value) return ''
  return planResult.value
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/^### (.+)$/gm, '<span class="plan-h3">$1</span>')
    .replace(/^## (.+)$/gm, '<span class="plan-h2">$1</span>')
    .replace(/^- (.+)$/gm, '<span class="plan-li">$1</span>')
    .replace(/\[来源(\d+)\]/g, '<span class="plan-ref">[$1]</span>')
    .replace(/\n\n/g, '</p><p>')
    .replace(/\n/g, '<br>')
})

/* ===== 检索测试 ===== */
const testQuestion = ref('')
const testLoading = ref(false)
const testResult = ref(null)

async function runTest() {
  if (!testQuestion.value.trim()) return
  testLoading.value = true
  try {
    testResult.value = await searchTest(testQuestion.value.trim())
  } finally {
    testLoading.value = false
  }
}

// 恢复该用户的当前会话(切页/刷新不丢);等待userInfo就绪再init,避免刷新时序落到guest桶
watch(
  () => userStore.userInfo?.username,
  u => { if (u) qaStore.init(u) },
  { immediate: true },
)
</script>

<template>
  <div class="rag-page">
    <PageHeader dark title="智能问答" subtitle="基于知识库的检索增强问答，回答附引用来源，无依据拒答">
      <div class="tab-bar">
        <button class="tab-btn" :class="{ active: activeTab === 'qa' }" @click="activeTab = 'qa'">
          <Bot :size="14" />问答
        </button>
        <button v-if="isVip" class="tab-btn" :class="{ active: activeTab === 'plan' }" @click="activeTab = 'plan'">
          <Sparkles :size="14" />AI计划
        </button>
        <button v-if="isAdmin" class="tab-btn" :class="{ active: activeTab === 'test' }" @click="activeTab = 'test'">
          <ClipboardList :size="14" />检索测试
        </button>
      </div>
    </PageHeader>

    <!-- ===== 问答 ===== -->
    <div v-show="activeTab === 'qa'" class="qa-layout">
      <div class="chat-panel">
        <div v-if="qaStore.viewingId" class="viewing-banner">
          <span>正在查看历史对话</span>
          <button type="button" @click="qaStore.backToCurrent()">返回当前对话</button>
        </div>
        <div ref="chatBox" class="chat-messages">
          <TransitionGroup name="msg">
            <div v-for="(msg, i) in messages" :key="i" class="msg-row" :class="msg.role">
              <div v-if="msg.role === 'ai'" class="msg-avatar ai">
                <Bot :size="17" :stroke-width="1.8" />
              </div>
              <div class="msg-content">
                <div class="msg-name" v-if="msg.role === 'ai'">智练助手</div>
                <div class="msg-name user" v-else>{{ userStore.userInfo?.nickname || '我' }}</div>
                <div class="msg-bubble" :class="{ refused: msg.refused }">
                  {{ msg.text }}
                </div>
              </div>
              <div v-if="msg.role === 'user'" class="msg-avatar user">
                {{ (userStore.userInfo?.nickname || '我')[0] }}
              </div>
            </div>
          </TransitionGroup>
          <div v-if="asking" class="msg-row ai">
            <div class="msg-avatar ai"><Bot :size="17" :stroke-width="1.8" /></div>
            <div class="msg-content">
              <div class="msg-name">智练助手</div>
              <div class="msg-bubble typing">
                <span class="dot-ping" /><span class="dot-ping" /><span class="dot-ping" />
              </div>
            </div>
          </div>
        </div>

        <div class="chat-footer">
          <div class="suggestion-row">
            <button v-for="s in suggestions" :key="s.text" class="suggestion-chip" @click="ask(s.text)">
              {{ s.text }}
            </button>
          </div>
          <div class="input-row">
            <el-input
              v-model="input"
              :placeholder="qaStore.viewingId ? '查看历史对话中…' : '输入你的问题...'"
              size="large"
              :disabled="asking || !!qaStore.viewingId"
              @keyup.enter="ask()"
            />
            <button class="send-btn" :disabled="asking || !input.trim() || !!qaStore.viewingId" @click="ask()">
              <Send :size="17" :stroke-width="2" />
            </button>
          </div>
        </div>
      </div>

      <!-- 历史对话面板 -->
      <div class="history-panel">
        <div class="hp-head">
          <b>历史对话</b>
          <button class="hp-new" type="button" :disabled="!!qaStore.viewingId" @click="qaStore.newChat()">新建对话</button>
        </div>
        <div class="hp-tip">当前对话自动保存，退出登录后归档到此处</div>
        <div class="hp-list">
          <div
            v-for="h in qaStore.history"
            :key="h.id"
            class="hp-item"
            :class="{ active: h.id === qaStore.viewingId }"
            @click="qaStore.openHistory(h.id)"
          >
            <b class="hp-title">{{ h.title }}</b>
            <span class="hp-meta">{{ h.time }} · {{ h.count }} 问</span>
            <i class="hp-del" title="删除" @click.stop="qaStore.removeHistory(h.id)">×</i>
          </div>
          <div v-if="!qaStore.history.length" class="hp-empty">暂无历史对话</div>
        </div>
        <button v-if="qaStore.history.length" class="hp-clear" type="button" @click="qaStore.clearHistory()">
          清空历史
        </button>
      </div>
    </div>

    <!-- ===== AI计划 ===== -->
    <div v-show="activeTab === 'plan'" class="plan-wrap">
      <div class="plan-hero">
        <div class="plan-hero-icon"><Sparkles :size="26" :stroke-width="1.6" /></div>
        <div>
          <h2 class="plan-hero-title">AI 健身计划</h2>
          <p class="plan-hero-sub">基于知识库检索生成 · 每条建议附引用依据 · VIP专享</p>
        </div>
      </div>

      <div class="plan-config">
        <div class="config-label">训练目标</div>
        <div class="goal-grid">
          <button
            v-for="g in goals"
            :key="g.value"
            class="goal-card"
            :class="{ active: planGoal === g.value }"
            :style="{ '--g': g.gradient }"
            @click="planGoal = g.value"
          >
            <b>{{ g.value }}</b>
            <span>{{ g.desc }}</span>
          </button>
        </div>

        <div class="config-label" style="margin-top: 20px">每周训练天数</div>
        <div class="day-picker">
          <button class="day-btn" :disabled="planDays <= 2" @click="changeDay(-1)"><Minus :size="15" /></button>
          <div class="day-value">
            <b>{{ planDays }}</b>
            <span>天 / 周</span>
          </div>
          <button class="day-btn" :disabled="planDays >= 6" @click="changeDay(1)"><Plus :size="15" /></button>
        </div>

        <div class="plan-actions">
          <button class="gen-btn" :disabled="planLoading" @click="genPlan">
            <Sparkles :size="16" :stroke-width="2" v-if="!planLoading" />
            <span v-if="planLoading" class="gen-spinner" />
            {{ planLoading ? '生成中' : '生成计划' }}
          </button>
        </div>

        <p class="disclaimer">
          本计划由 AI 基于知识库生成，仅供参考，不构成医疗建议。<br>开始新训练计划前建议咨询专业教练。
        </p>
      </div>

      <div v-if="planLoading" class="plan-loading">
        <div class="loading-ring" />
        <p>AI 正在检索知识库并生成个性化计划...</p>
      </div>

      <div v-if="planResult && !planLoading" class="plan-result">
        <div class="result-head">
          <div class="result-tag">{{ planGoal }} · {{ planDays }}天/周</div>
        </div>
        <div class="result-body" v-html="renderedPlan" />
      </div>
    </div>

    <!-- ===== 检索测试 ===== -->
    <div v-show="activeTab === 'test'" class="test-panel">
      <div class="test-input panel-dark">
        <el-input
          v-model="testQuestion"
          placeholder="输入测试问题，查看全部召回片段与得分排序..."
          size="large"
          @keyup.enter="runTest"
        />
        <el-button type="primary" size="large" :loading="testLoading" @click="runTest">测试</el-button>
      </div>
      <div v-if="testResult" class="test-result panel-dark">
        <div class="test-summary">
          <span><b>{{ testResult.totalChunks }}</b> 个分块</span>
          <span>依据阈值 <b>{{ (testResult.threshold * 100).toFixed(0) }}%</b></span>
          <span>拒答阈值 <b>{{ (testResult.refuseThreshold * 100).toFixed(0) }}%</b></span>
        </div>
        <div v-for="(hit, i) in testResult.hits" :key="i" class="hit-row" :class="{ pass: hit.passThreshold }">
          <div class="hit-head">
            <span class="hit-rank">#{{ i + 1 }}</span>
            <div class="hit-score-track">
              <div class="hit-score-bar" :style="{ width: Math.min(100, hit.score * 200) + '%' }" :class="{ pass: hit.passThreshold }" />
            </div>
            <span class="hit-score-num" :class="{ pass: hit.passThreshold }">{{ (hit.score * 100).toFixed(1) }}%</span>
            <span class="hit-doc">{{ hit.docTitle }}</span>
            <span v-if="hit.passThreshold" class="hit-badge ok">依据</span>
            <span v-else class="hit-badge no">排除</span>
          </div>
          <p class="hit-content">{{ hit.content }}</p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rag-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    radial-gradient(ellipse 500px 280px at 10% 100%, rgba(91, 155, 213, 0.05), transparent 60%),
    #0e1013;
}
.panel-dark {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 20px;
}

/* ===== Tabs ===== */
.tab-bar { display: flex; gap: 6px; }
.tab-btn {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 6px 14px; border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #aab2bf; font-size: 12.5px; cursor: pointer;
  transition: all 0.15s;
}
.tab-btn.active {
  background: var(--sf-accent); border-color: var(--sf-accent); color: #fff;
  box-shadow: 0 2px 12px rgba(255, 91, 46, 0.3);
}

/* ============================================================ */
/* ===== 问答                                                  */
/* ============================================================ */
.qa-layout {
  display: grid;
  grid-template-columns: 1fr 262px;
  gap: 14px;
  height: calc(100vh - 160px);
}

@media (max-width: 1080px) {
  .qa-layout {
    grid-template-columns: 1fr;
  }
  .history-panel {
    max-height: 220px;
  }
}

/* 历史对话面板 */
.history-panel {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.hp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 14px 6px;
}
.hp-head b {
  font-size: 14px;
  color: #e8eaee;
}
.hp-new {
  font-size: 12px;
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.1);
  border: 1px solid rgba(255, 91, 46, 0.35);
  border-radius: 999px;
  padding: 3px 10px;
  cursor: pointer;
}
.hp-new:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
.hp-tip {
  padding: 0 14px 10px;
  font-size: 11px;
  color: #7a8494;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}
.hp-list {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
}
.hp-list::-webkit-scrollbar { width: 4px; }
.hp-list::-webkit-scrollbar-thumb { background: #333a45; border-radius: 4px; }
.hp-item {
  position: relative;
  padding: 9px 26px 9px 10px;
  border-radius: 10px;
  cursor: pointer;
  border: 1px solid transparent;
}
.hp-item:hover {
  background: rgba(255, 255, 255, 0.04);
}
.hp-item.active {
  background: rgba(255, 91, 46, 0.08);
  border-color: rgba(255, 91, 46, 0.35);
}
.hp-title {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  color: #dce2eb;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hp-meta {
  display: block;
  margin-top: 3px;
  font-size: 10.5px;
  color: #7a8494;
}
.hp-del {
  position: absolute;
  right: 8px;
  top: 8px;
  font-style: normal;
  font-size: 13px;
  color: #7a8494;
  cursor: pointer;
  display: none;
}
.hp-item:hover .hp-del { display: block; }
.hp-del:hover { color: #ff8fa8; }
.hp-empty {
  padding: 22px 10px;
  text-align: center;
  font-size: 12px;
  color: #7a8494;
}
.hp-clear {
  margin: 8px 14px 14px;
  padding: 6px;
  font-size: 12px;
  color: #7a8494;
  background: none;
  border: 1px dashed rgba(255, 255, 255, 0.14);
  border-radius: 9px;
  cursor: pointer;
}
.hp-clear:hover {
  color: #ff8fa8;
  border-color: rgba(255, 143, 168, 0.4);
}
.viewing-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 14px;
  font-size: 12.5px;
  color: #ffc07a;
  background: rgba(255, 184, 107, 0.08);
  border-bottom: 1px solid rgba(255, 184, 107, 0.25);
}
.viewing-banner button {
  font-size: 12px;
  color: #ff8f6f;
  background: none;
  border: 1px solid rgba(255, 91, 46, 0.4);
  border-radius: 999px;
  padding: 2px 10px;
  cursor: pointer;
}

.chat-panel {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* --- 消息列表 --- */
.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 20px 18px;
  scrollbar-width: none;
}
.chat-messages::-webkit-scrollbar { display: none; }

.msg-row {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
  align-items: flex-start;
}
.msg-row.user { flex-direction: row-reverse; }

.msg-avatar {
  width: 36px; height: 36px;
  flex-shrink: 0;
  border-radius: 11px;
  display: flex; align-items: center; justify-content: center;
  font-size: 14px; font-weight: 700;
}
.msg-avatar.ai {
  background: linear-gradient(135deg, #ff5b2e 0%, #ff8f6f 100%);
  color: #fff;
  box-shadow: 0 2px 10px rgba(255, 91, 46, 0.3);
}
.msg-avatar.user {
  background: rgba(91, 155, 213, 0.15);
  color: #7dabd8;
  border: 1px solid rgba(91, 155, 213, 0.25);
}

.msg-content { display: flex; flex-direction: column; gap: 4px; max-width: 70%; }
.msg-name {
  font-size: 11px; color: #565f6e; font-weight: 600;
  padding: 0 4px;
}
.msg-name.user { text-align: right; color: #4a6a85; }

.msg-bubble {
  padding: 10px 16px;
  border-radius: 4px 16px 16px 16px;
  font-size: 13.5px;
  line-height: 1.75;
  background: rgba(255, 255, 255, 0.05);
  color: #d6dae1;
  border: 1px solid rgba(255, 255, 255, 0.04);
}
.msg-row.user .msg-bubble {
  background: linear-gradient(135deg, rgba(255, 91, 46, 0.18), rgba(255, 143, 111, 0.12));
  color: #ff8f6f;
  border-color: rgba(255, 91, 46, 0.15);
  border-radius: 16px 4px 16px 16px;
}
.msg-bubble.refused {
  border: 1px dashed rgba(255, 143, 111, 0.35);
  background: rgba(255, 91, 46, 0.04);
  color: #9aa3b2;
}

/* 打字动画 */
.typing {
  display: inline-flex;
  gap: 4px;
  align-items: center;
  padding: 14px 16px;
}
.dot-ping {
  width: 6px; height: 6px;
  border-radius: 50%;
  background: #ff8f6f;
  animation: dotBounce 1.2s infinite;
}
.dot-ping:nth-child(2) { animation-delay: 0.15s; }
.dot-ping:nth-child(3) { animation-delay: 0.3s; }
@keyframes dotBounce {
  0%, 60%, 100% { transform: translateY(0); opacity: 0.4; }
  30% { transform: translateY(-5px); opacity: 1; }
}

/* 消息入场动画 */
.msg-enter-active { transition: all 0.3s ease; }
.msg-enter-from { opacity: 0; transform: translateY(10px); }

/* --- 底部输入区 --- */
.chat-footer {
  border-top: 1px solid rgba(255, 255, 255, 0.05);
  background: rgba(0, 0, 0, 0.15);
}
.suggestion-row {
  display: flex; gap: 6px; padding: 10px 14px 4px;
  flex-wrap: wrap;
}
.suggestion-chip {
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: rgba(255, 255, 255, 0.03);
  border-radius: 999px;
  padding: 4px 12px;
  font-size: 11.5px;
  color: #8a92a0;
  cursor: pointer;
  transition: all 0.15s;
}
.suggestion-chip:hover {
  border-color: var(--sf-accent);
  color: #ff8f6f;
  background: rgba(255, 91, 46, 0.06);
}

.input-row {
  display: flex; gap: 8px;
  padding: 8px 14px 12px;
  align-items: center;
}
.input-row :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
  border-radius: 12px;
}
.input-row :deep(.el-input__wrapper:focus-within) {
  border-color: var(--sf-accent);
}

.send-btn {
  width: 42px; height: 42px;
  flex-shrink: 0;
  border: none;
  border-radius: 12px;
  background: linear-gradient(135deg, #ff5b2e, #ff7d59);
  color: #fff;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.15s;
  box-shadow: 0 2px 10px rgba(255, 91, 46, 0.25);
}
.send-btn:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 4px 14px rgba(255, 91, 46, 0.35); }
.send-btn:disabled { opacity: 0.4; cursor: not-allowed; }

/* ============================================================ */
/* ===== 引用面板                                              */
/* ============================================================ */
.citation-panel {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px;
  overflow-y: auto;
  scrollbar-width: none;
}
.citation-panel::-webkit-scrollbar { display: none; }

.cp-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 14px;
  padding-bottom: 10px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}
.cp-icon { color: var(--sf-accent); }

.cp-empty {
  text-align: center;
  color: #4d5563;
  font-size: 12px;
  padding: 50px 0;
  line-height: 1.8;
}
.cp-empty-icon {
  display: block;
  margin: 0 auto 12px;
  color: #2a2f3a;
}

/* 拒答 */
.refused-box {
  text-align: center;
  padding: 24px 14px;
  border-radius: 12px;
  background: rgba(255, 91, 46, 0.05);
  border: 1px dashed rgba(255, 91, 46, 0.25);
}
.refused-icon {
  width: 36px; height: 36px;
  margin: 0 auto 10px;
  border-radius: 50%;
  background: rgba(255, 91, 46, 0.12);
  color: #ff8f6f;
  font-size: 18px; font-weight: 800;
  display: flex; align-items: center; justify-content: center;
}
.refused-title { font-size: 14px; font-weight: 700; color: #ff8f6f; }
.refused-desc { font-size: 11.5px; color: #7a8494; line-height: 1.7; margin-top: 8px; }

/* 引用卡片 */
.cite-card {
  display: flex;
  gap: 10px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  padding: 12px;
  margin-bottom: 8px;
  transition: border-color 0.15s;
}
.cite-card:hover { border-color: rgba(255, 91, 46, 0.25); }

.cite-badge {
  width: 22px; height: 22px;
  flex-shrink: 0;
  border-radius: 7px;
  background: linear-gradient(135deg, #ff5b2e, #ff8f6f);
  color: #fff;
  font-size: 11px; font-weight: 700;
  display: flex; align-items: center; justify-content: center;
}

.cite-body { flex: 1; min-width: 0; }
.cite-title { font-size: 12.5px; font-weight: 600; color: #e8eaee; margin-bottom: 4px; }
.cite-snapshot {
  font-size: 11.5px;
  color: #7a8494;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.cite-enter-active { transition: all 0.3s ease; }
.cite-enter-from { opacity: 0; transform: translateX(10px); }

/* ============================================================ */
/* ===== AI计划                                                */
/* ============================================================ */
.plan-wrap {
  max-width: 860px;
  margin: 0 auto;
}

.plan-hero {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 24px 28px;
  border-radius: var(--sf-radius);
  background:
    radial-gradient(ellipse 300px 120px at 90% 0%, rgba(255, 91, 46, 0.12), transparent 70%),
    linear-gradient(135deg, #1a1e26, #1c1720);
  border: 1px solid rgba(255, 255, 255, 0.06);
  margin-bottom: 16px;
}
.plan-hero-icon {
  width: 52px; height: 52px;
  border-radius: 15px;
  background: linear-gradient(135deg, #ff5b2e, #ff8f6f);
  color: #fff;
  display: flex; align-items: center; justify-content: center;
  box-shadow: 0 4px 16px rgba(255, 91, 46, 0.3);
}
.plan-hero-title {
  font-family: var(--sf-display-font);
  font-size: 22px;
  color: #f2f4f7;
  letter-spacing: 1px;
}
.plan-hero-sub {
  font-size: 12.5px;
  color: #7a8494;
  margin-top: 4px;
}

/* --- 配置区 --- */
.plan-config {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 22px 26px;
  margin-bottom: 16px;
}

.config-label {
  font-size: 13px;
  font-weight: 700;
  color: #aab2bf;
  margin-bottom: 10px;
}

.goal-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}
.goal-card {
  border: 1.5px solid rgba(255, 255, 255, 0.08);
  border-radius: 14px;
  padding: 16px 12px;
  background: rgba(255, 255, 255, 0.02);
  cursor: pointer;
  text-align: center;
  transition: all 0.2s;
  font-family: inherit;
  position: relative;
  overflow: hidden;
}
.goal-card::before {
  content: '';
  position: absolute;
  inset: 0;
  background: var(--g);
  opacity: 0;
  transition: opacity 0.2s;
}
.goal-card.active {
  border-color: transparent;
  transform: translateY(-2px);
}
.goal-card.active::before { opacity: 0.12; }
.goal-card.active {
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.2);
}

.goal-card b {
  position: relative;
  display: block;
  font-size: 15px;
  color: #e8eaee;
  margin-bottom: 4px;
}
.goal-card span {
  position: relative;
  font-size: 11px;
  color: #7a8494;
}

/* 天数选择 */
.day-picker {
  display: inline-flex;
  align-items: center;
  gap: 16px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 14px;
  padding: 8px 12px;
}
.day-btn {
  width: 34px; height: 34px;
  border: none;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.06);
  color: #aab2bf;
  cursor: pointer;
  display: flex; align-items: center; justify-content: center;
  transition: all 0.15s;
}
.day-btn:hover:not(:disabled) { background: var(--sf-accent); color: #fff; }
.day-btn:disabled { opacity: 0.3; cursor: not-allowed; }

.day-value {
  display: flex;
  align-items: baseline;
  gap: 4px;
  min-width: 60px;
  justify-content: center;
}
.day-value b {
  font-size: 26px;
  font-weight: 800;
  color: #f2f4f7;
}
.day-value span {
  font-size: 12px;
  color: #7a8494;
}

/* 生成按钮 */
.plan-actions { margin-top: 22px; }
.gen-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 12px 32px;
  border: none;
  border-radius: 14px;
  background: linear-gradient(135deg, #ff5b2e, #ff7d59);
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 2px;
  cursor: pointer;
  transition: all 0.2s;
  box-shadow: 0 4px 16px rgba(255, 91, 46, 0.3);
  font-family: inherit;
}
.gen-btn:hover:not(:disabled) {
  transform: translateY(-2px);
  box-shadow: 0 6px 20px rgba(255, 91, 46, 0.4);
}
.gen-btn:disabled { opacity: 0.6; cursor: not-allowed; }

.gen-spinner {
  width: 16px; height: 16px;
  border: 2px solid rgba(255, 255, 255, 0.3);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg); } }

.disclaimer {
  margin-top: 18px;
  font-size: 11.5px;
  color: #565f6e;
  text-align: center;
  line-height: 1.7;
}

/* 加载中 */
.plan-loading {
  text-align: center;
  padding: 60px 0;
}
.loading-ring {
  width: 48px; height: 48px;
  margin: 0 auto 18px;
  border: 3px solid rgba(255, 91, 46, 0.15);
  border-top-color: var(--sf-accent);
  border-radius: 50%;
  animation: spin 0.9s linear infinite;
}
.plan-loading p {
  font-size: 13.5px;
  color: #8a92a0;
}

/* 计划结果 */
.plan-result {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  overflow: hidden;
}

.result-head {
  padding: 14px 20px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.05);
  background: rgba(255, 91, 46, 0.04);
}
.result-tag {
  display: inline-flex;
  padding: 4px 14px;
  border-radius: 999px;
  background: linear-gradient(135deg, rgba(255, 91, 46, 0.15), rgba(255, 143, 111, 0.1));
  border: 1px solid rgba(255, 91, 46, 0.25);
  color: #ff8f6f;
  font-size: 12.5px;
  font-weight: 600;
}

.result-body {
  padding: 20px 24px;
  font-size: 13.5px;
  color: #c6cbd4;
  line-height: 1.9;
}
.result-body :deep(strong) {
  color: #f2f4f7;
}
.result-body :deep(.plan-h2),
.result-body :deep(.plan-h3) {
  display: block;
  font-size: 15px;
  font-weight: 700;
  color: #ff8f6f;
  margin: 18px 0 8px;
  padding-bottom: 6px;
  border-bottom: 1px solid rgba(255, 91, 46, 0.15);
}
.result-body :deep(.plan-h2)::before,
.result-body :deep(.plan-h3)::before {
  content: '';
  display: inline-block;
  width: 4px;
  height: 14px;
  border-radius: 2px;
  background: var(--sf-accent);
  margin-right: 8px;
}
.result-body :deep(.plan-li) {
  display: block;
  padding-left: 14px;
  position: relative;
}
.result-body :deep(.plan-li)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0.65em;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: rgba(255, 143, 111, 0.5);
}
.result-body :deep(.plan-ref) {
  display: inline-block;
  padding: 0 5px;
  border-radius: 4px;
  background: rgba(255, 91, 46, 0.1);
  color: #ff8f6f;
  font-size: 11px;
  font-weight: 600;
  margin-left: 2px;
}

/* ============================================================ */
/* ===== 检索测试                                              */
/* ============================================================ */
.test-panel { max-width: 900px; }
.test-input {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
}
.test-input :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
}
.test-summary {
  display: flex;
  gap: 24px;
  margin-bottom: 14px;
  font-size: 12.5px;
  color: #7a8494;
}
.test-summary b { color: #e8eaee; }

.hit-row {
  border: 1px solid rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  padding: 12px 16px;
  margin-bottom: 8px;
}
.hit-row.pass { border-color: rgba(62, 200, 176, 0.2); }
.hit-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.hit-rank { font-size: 12px; color: #565f6e; font-weight: 700; width: 28px; }

.hit-score-track {
  flex: 0 0 100px;
  height: 4px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.06);
  overflow: hidden;
}
.hit-score-bar {
  height: 100%;
  border-radius: 2px;
  background: #4d5563;
  transition: width 0.3s;
}
.hit-score-bar.pass { background: linear-gradient(90deg, #3ec8b0, #5ad4bd); }

.hit-score-num {
  font-size: 12.5px;
  font-weight: 700;
  color: #6e747f;
  width: 52px;
  text-align: right;
}
.hit-score-num.pass { color: #3ec8b0; }
.hit-doc { font-size: 12.5px; color: #d6dae1; flex: 1; }

.hit-badge {
  font-size: 10.5px;
  padding: 2px 10px;
  border-radius: 999px;
  font-weight: 600;
}
.hit-badge.ok { background: rgba(62, 200, 176, 0.1); color: #3ec8b0; border: 1px solid rgba(62, 200, 176, 0.3); }
.hit-badge.no { background: rgba(255, 255, 255, 0.04); color: #6e747f; border: 1px solid rgba(255, 255, 255, 0.08); }

.hit-content {
  font-size: 12px;
  color: #7a8494;
  line-height: 1.7;
}
</style>
