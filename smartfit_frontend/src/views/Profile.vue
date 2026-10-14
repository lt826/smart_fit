<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import QRCode from 'qrcode'
import { Camera, CircleDollarSign, Crown, KeyRound, Medal, ShieldCheck } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { changePassword, updateProfile, uploadImage } from '@/api/auth'
import { createRecharge, createVipOrder, getRechargeTiers, getVipPlans, queryPayOrder } from '@/api/pay'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const user = computed(() => userStore.userInfo)
const isMember = computed(() => user.value?.role === 'member')
const isVip = computed(() => user.value?.level === 1)

const roleText = { admin: '管理员', coach: '教练', member: '会员' }
const roleTagType = { admin: 'danger', coach: 'warning', member: 'primary' }
const levelText = { 0: '普通会员', 1: 'VIP会员' }
const tierText = { 0: '普通教练', 1: '金牌教练' }

/* ===== 头像 ===== */
const avatarUploading = ref(false)
const fileRef = ref()

async function onAvatarChange(e) {
  const file = e.target.files?.[0]
  if (!file) return
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning('图片不能超过2MB')
    return
  }
  avatarUploading.value = true
  try {
    const { url } = await uploadImage(file)
    await updateProfile({ avatar: url })
    await userStore.fetchUserInfo()
    ElMessage.success('头像已更新')
  } catch {
    // 拦截器已弹出具体错误(格式/大小/网络),这里只需终止
  } finally {
    avatarUploading.value = false
    e.target.value = ''
  }
}

/* ===== 昵称 ===== */
const nicknameEditing = ref(false)
const nicknameSaving = ref(false)
const nicknameForm = reactive({ value: '' })

function startNickname() {
  nicknameForm.value = user.value?.nickname || ''
  nicknameEditing.value = true
}

async function saveNickname() {
  if (!nicknameForm.value.trim()) {
    ElMessage.warning('昵称不能为空')
    return
  }
  nicknameSaving.value = true
  try {
    await updateProfile({ nickname: nicknameForm.value.trim() })
    await userStore.fetchUserInfo()
    ElMessage.success('昵称已更新')
    nicknameEditing.value = false
  } finally {
    nicknameSaving.value = false
  }
}

/* ===== 支付(充值/VIP) ===== */
const rechargeVisible = ref(false)
const vipVisible = ref(false)
const tiers = ref([])
const plans = ref([])
const customAmount = ref('')
const paying = ref(false)

/* 轮询状态 */
const pollVisible = ref(false)
const pollStatus = ref('WAITING') // WAITING|PAID|TIMEOUT
const qrImg = ref('') // 站内二维码(扫码模式)
let pollTimer = null
let pollCount = 0

async function openRecharge() {
  rechargeVisible.value = true
  if (!tiers.value.length) {
    tiers.value = Object.entries(await getRechargeTiers()).map(([amt, bonus]) => ({
      amount: Number(amt),
      bonus: Number(bonus),
    }))
  }
}

async function openVip() {
  vipVisible.value = true
  if (!plans.value.length) {
    plans.value = await getVipPlans()
  }
}

function openPayWindow(payForm) {
  const w = window.open('about:blank', '_blank')
  if (!w) {
    ElMessage.warning('浏览器拦截了支付窗口，请允许弹窗后重试')
    return false
  }
  w.document.write(payForm)
  w.document.close()
  return true
}

async function startPay(orderPromise) {
  paying.value = true
  try {
    const data = await orderPromise
    if (data.qrCode) {
      // 扫码模式:站内渲染二维码,不开新窗口
      qrImg.value = await QRCode.toDataURL(data.qrCode, { width: 220, margin: 1 })
    } else if (data.payForm) {
      qrImg.value = ''
      if (!openPayWindow(data.payForm)) return
    }
    rechargeVisible.value = false
    vipVisible.value = false
    pollStatus.value = 'WAITING'
    pollVisible.value = true
    pollCount = 0
    pollTimer = setInterval(async () => {
      pollCount++
      const res = await queryPayOrder(data.outTradeNo).catch(() => ({ status: 'UNPAID' }))
      if (res.status === 'PAID') {
        stopPoll('PAID')
        ElMessage.success('支付成功，已到账')
        await userStore.fetchUserInfo()
      } else if (pollCount > 90) {
        stopPoll('TIMEOUT')
      }
    }, 2000)
  } finally {
    paying.value = false
  }
}

function stopPoll(status) {
  clearInterval(pollTimer)
  pollTimer = null
  pollStatus.value = status
}

onBeforeUnmount(() => clearInterval(pollTimer))

function doRecharge(amount) {
  if (!amount || amount < 1) {
    ElMessage.warning('请输入有效金额')
    return
  }
  startPay(createRecharge(amount))
}

async function doVip(planCode) {
  paying.value = true
  try {
    // 余额优先:足够直接扣款,VIP即时生效
    const r = await createVipOrder(planCode, 'BALANCE').catch(() => null)
    if (r && r.paid) {
      vipVisible.value = false
      ElMessage.success('已用余额支付，VIP已生效')
      await userStore.fetchUserInfo()
      return
    }
    // 余额不足 → 支付宝扫码(全额)
    await startPay(createVipOrder(planCode, 'QR'))
  } finally {
    paying.value = false
  }
}

function closePoll() {
  pollVisible.value = false
}

/* ===== 修改密码 ===== */
const pwdVisible = ref(false)
const pwdSaving = ref(false)
const pwdRef = ref()
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const pwdRules = {
  oldPassword: [{ required: true, message: '请输入旧密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '长度需在6-32之间', trigger: 'blur' },
  ],
  confirm: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_, v, cb) => (v === pwdForm.newPassword ? cb() : cb(new Error('两次输入不一致'))),
      trigger: 'blur',
    },
  ],
}

function submitPwd() {
  pwdRef.value.validate(async valid => {
    if (!valid) return
    pwdSaving.value = true
    try {
      await changePassword({ oldPassword: pwdForm.oldPassword, newPassword: pwdForm.newPassword })
      ElMessage.success('密码已修改，请重新登录')
      pwdVisible.value = false
      userStore.reset()
      location.href = '/login'
    } finally {
      pwdSaving.value = false
    }
  })
}

onMounted(async () => {
  if (userStore.token && !userStore.userInfo) {
    await userStore.fetchUserInfo().catch(() => {})
  }
})
</script>

<template>
  <div class="profile-page">
    <PageHeader dark title="个人中心" subtitle="账号信息、头像与密码管理" />

    <!-- 头像与基本信息 -->
    <div class="panel profile-head" v-if="user">
      <div class="avatar-wrap">
        <img v-if="user.avatar" :src="user.avatar" class="big-avatar-img" alt="头像" />
        <span v-else class="big-avatar">{{ (user.nickname || '用')[0] }}</span>
        <button class="avatar-btn" type="button" :disabled="avatarUploading" @click="fileRef.click()">
          <Camera :size="13" :stroke-width="2.2" />
        </button>
        <input ref="fileRef" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="onAvatarChange" />
      </div>
      <div class="profile-name">
        <div class="name-line">
          <template v-if="!nicknameEditing">
            <strong>{{ user.nickname }}</strong>
            <button class="nick-edit" type="button" @click="startNickname">改</button>
          </template>
          <template v-else>
            <el-input v-model="nicknameForm.value" size="small" style="width: 160px" maxlength="50" />
            <el-button size="small" type="primary" :loading="nicknameSaving" @click="saveNickname">保存</el-button>
          </template>
          <el-tag :type="roleTagType[user.role]" effect="light" size="small">{{ roleText[user.role] }}</el-tag>
          <el-tag v-if="user.role === 'member'" :type="user.level === 1 ? 'warning' : 'info'" effect="plain" size="small">
            {{ isVip ? 'VIP会员' : '普通会员' }}
          </el-tag>
          <span v-if="isVip && user.vipExpireTime" class="vip-expire">{{ user.vipExpireTime.slice(0, 10) }} 到期</span>
          <el-tag v-if="user.role === 'coach'" :type="user.tier === 1 ? 'warning' : 'info'" effect="plain" size="small">
            {{ tierText[user.tier] }}
          </el-tag>
        </div>
        <p class="profile-sub">{{ user.username }} · {{ user.phone }}</p>
      </div>
      <div class="head-actions">
        <el-button v-if="isMember" plain type="warning" @click="openRecharge">
          <CircleDollarSign :size="14" style="margin-right: 5px" />充值
        </el-button>
        <el-button v-if="isMember" plain type="primary" @click="openVip">
          <Crown :size="14" style="margin-right: 5px" />{{ isVip ? '续费VIP' : '升级VIP' }}
        </el-button>
        <el-button plain type="primary" @click="pwdVisible = true">
          <KeyRound :size="14" style="margin-right: 5px" />修改密码
        </el-button>
      </div>
    </div>

    <!-- 详细信息 -->
    <div class="panel" v-if="user">
      <el-descriptions :column="2" border>
        <el-descriptions-item label="用户ID">{{ user.id }}</el-descriptions-item>
        <el-descriptions-item label="用户名">{{ user.username }}</el-descriptions-item>
        <el-descriptions-item label="昵称">{{ user.nickname }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ user.phone }}</el-descriptions-item>
        <template v-if="user.role === 'member'">
          <el-descriptions-item label="账户余额">￥{{ Number(user.balance ?? 0).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="信用分">{{ user.creditScore }}</el-descriptions-item>
        </template>
        <template v-if="user.role === 'coach'">
          <el-descriptions-item label="专长">{{ user.specialty || '—' }}</el-descriptions-item>
          <el-descriptions-item label="教练等级">
            <el-tag :type="user.tier === 1 ? 'warning' : 'info'" effect="dark" size="small" round>
              {{ tierText[user.tier] }}
            </el-tag>
          </el-descriptions-item>
        </template>
      </el-descriptions>
      <div v-if="user.role === 'member'" class="credit-chip">
        <ShieldCheck :size="17" :stroke-width="1.9" />
        <span>信用分 <b>{{ user.creditScore }}</b></span>
      </div>
      <div v-if="user.role === 'coach'" class="coach-score-card" :class="{ 'is-gold': user.tier === 1 }">
        <div class="csc-head">
          <Medal :size="17" :stroke-width="1.9" :class="{ gold: user.tier === 1 }" />
          <span>综合评分</span>
          <b class="csc-value">{{ user.avgScore != null ? Number(user.avgScore).toFixed(1) : '—' }}</b>
          <span class="csc-total">/ 10</span>
          <el-tag :type="user.tier === 1 ? 'warning' : 'info'" effect="dark" size="small" round>
            {{ tierText[user.tier] }}
          </el-tag>
        </div>
        <div class="csc-bar">
          <i :class="{ gold: user.tier === 1 }" :style="{ width: (user.avgScore ? Math.min(user.avgScore, 10) * 10 : 0) + '%' }" />
        </div>
        <span class="csc-hint">{{ user.avgScore != null ? '8分及以上为金牌教练 · 会员核销后的评价实时累积' : '暂无评价 · 会员核销课程后给出的星级将累积为您的评分（5星=10分）' }}</span>
      </div>
    </div>

    <!-- 充值弹窗 -->
    <el-dialog v-model="rechargeVisible" title="余额充值" width="480px">
      <div class="tier-grid">
        <button
          v-for="t in tiers"
          :key="t.amount"
          class="tier-card"
          type="button"
          :disabled="paying"
          @click="doRecharge(t.amount)"
        >
          <b>￥{{ t.amount }}</b>
          <span v-if="t.bonus > 0" class="tier-bonus">送 ￥{{ t.bonus }}</span>
          <span v-else class="tier-bonus none">无赠送</span>
        </button>
      </div>
      <div class="custom-row">
        <el-input v-model="customAmount" placeholder="任意金额(无赠送)" type="number" min="1" />
        <el-button type="primary" :loading="paying" @click="doRecharge(Number(customAmount))">去充值</el-button>
      </div>
      <p class="pay-hint">支付通过支付宝沙箱完成（演示环境），到账后余额即时更新</p>
    </el-dialog>

    <!-- VIP弹窗 -->
    <el-dialog v-model="vipVisible" title="VIP 会员" width="520px">
      <div class="plan-grid">
        <button v-for="p in plans" :key="p.code" class="plan-card" type="button" :disabled="paying" @click="doVip(p.code)">
          <span class="plan-name">{{ p.name }}</span>
          <b class="plan-price">￥{{ Number(p.price) }}</b>
          <span class="plan-per">折合￥{{ Math.round(Number(p.price) / ({ MONTH: 1, QUARTER: 3, YEAR: 12 })[p.code]) }}/月</span>
        </button>
      </div>
      <p class="pay-hint">当前余额 ￥{{ Number(user.balance ?? 0).toFixed(2) }}：余额足够时自动余额支付，不足时支付宝扫码（全额）</p>
      <p class="pay-hint">VIP权益：课程8折 · 7天预约期 · 金牌教练课 · 并行5单 · 宽松取消；续费从当前到期时间叠加</p>
    </el-dialog>

    <!-- 支付轮询弹窗 -->
    <el-dialog v-model="pollVisible" :title="pollStatus === 'PAID' ? '支付完成' : '等待支付'" width="360px" :close-on-click-modal="false">
      <div class="poll-body">
        <template v-if="pollStatus === 'WAITING'">
          <img v-if="qrImg" :src="qrImg" alt="支付二维码" class="qr-img" />
          <div v-else class="poll-spinner" />
          <p v-if="qrImg">用<b>支付宝App</b>（沙箱环境请用沙箱钱包）扫码付款<br />本页自动确认到账</p>
          <p v-else>已在新窗口打开支付宝收银台<br />完成支付后本页自动确认到账</p>
        </template>
        <template v-else-if="pollStatus === 'PAID'">
          <div class="poll-ok">✓</div>
          <p>支付成功，已到账</p>
        </template>
        <template v-else>
          <p>等待超时。若已付款请稍后刷新页面；<br />未支付可重新发起。</p>
        </template>
      </div>
      <template #footer>
        <el-button v-if="pollStatus !== 'WAITING'" type="primary" @click="closePoll">好的</el-button>
      </template>
    </el-dialog>

    <!-- 修改密码弹窗 -->
    <el-dialog v-model="pwdVisible" title="修改密码" width="400px">
      <el-form ref="pwdRef" :model="pwdForm" :rules="pwdRules" label-position="top">
        <el-form-item label="旧密码" prop="oldPassword">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirm">
          <el-input v-model="pwdForm.confirm" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSaving" @click="submitPwd">确认修改</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 深色驾驶舱风:全幅深底+内容列居中(与其它内容页一致) */
.profile-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.profile-page > * {
  width: 100%;
  max-width: 820px;
}

.profile-head {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 14px;
}

.avatar-wrap {
  position: relative;
  width: 64px;
  height: 64px;
  flex-shrink: 0;
}
.big-avatar {
  width: 64px;
  height: 64px;
  border-radius: 18px;
  background: var(--sf-accent-soft);
  color: var(--sf-accent);
  font-size: 26px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
}
.big-avatar-img {
  width: 64px;
  height: 64px;
  border-radius: 18px;
  object-fit: cover;
}
.avatar-btn {
  position: absolute;
  right: -4px;
  bottom: -4px;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  border: 2px solid #fff;
  background: var(--sf-accent);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.avatar-btn:disabled {
  opacity: 0.6;
}

.profile-name {
  flex: 1;
}
.name-line {
  display: flex;
  align-items: center;
  gap: 8px;
}
.name-line strong {
  font-size: 17px;
  color: #f2f4f7;
}
.nick-edit {
  border: none;
  background: none;
  color: var(--sf-text-3);
  font-size: 12px;
  cursor: pointer;
}
.nick-edit:hover {
  color: var(--sf-accent);
}
.profile-sub {
  margin-top: 5px;
  font-size: 12.5px;
  color: var(--sf-text-3);
}

.head-actions {
  flex-shrink: 0;
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.vip-expire {
  font-size: 11.5px;
  color: #b8860b;
}

/* ===== 充值/VIP弹窗 ===== */
.tier-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}
.tier-card {
  border: 1px solid var(--sf-line);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.04);
  padding: 14px 8px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  transition: all 0.15s;
  font-family: inherit;
}
.tier-card:hover {
  border-color: var(--sf-accent);
  transform: translateY(-2px);
}
.tier-card b {
  font-size: 20px;
  color: #f2f4f7;
}
.tier-bonus {
  font-size: 12px;
  color: #fff;
  background: var(--sf-accent);
  border-radius: 999px;
  padding: 1px 10px;
}
.tier-bonus.none {
  background: #c0c4cc;
}
.custom-row {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}
.pay-hint {
  margin-top: 12px;
  font-size: 12px;
  color: var(--sf-text-3);
  text-align: center;
}

.plan-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}
.plan-card {
  border: 1px solid var(--sf-line);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.04);
  padding: 16px 6px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  transition: all 0.15s;
  font-family: inherit;
}
.plan-card:hover {
  border-color: #b8860b;
  transform: translateY(-2px);
}
.plan-name {
  font-size: 14px;
  color: var(--sf-text-2);
}
.plan-price {
  font-size: 22px;
  color: #b8860b;
}
.plan-per {
  font-size: 11px;
  color: var(--sf-text-3);
}

.poll-body {
  text-align: center;
  padding: 10px 0;
}
.poll-body p {
  margin-top: 14px;
  font-size: 13.5px;
  color: var(--sf-text-2);
  line-height: 1.8;
}
.poll-spinner {
  width: 40px;
  height: 40px;
  margin: 0 auto;
  border-radius: 50%;
  border: 3px solid var(--sf-line);
  border-top-color: var(--sf-accent);
  animation: spin 0.9s linear infinite;
}

.qr-img {
  width: 220px;
  height: 220px;
  margin: 0 auto;
  display: block;
  border-radius: 10px;
}
@keyframes spin {
  to { transform: rotate(360deg); }
}
.poll-ok {
  width: 44px;
  height: 44px;
  margin: 0 auto;
  border-radius: 50%;
  background: #67c23a;
  color: #fff;
  font-size: 24px;
  line-height: 44px;
}

.panel :deep(.el-descriptions__label) {
  color: #8a92a0;
  font-weight: 400;
}
.panel :deep(.el-descriptions__content) {
  color: #f2f4f7;
}
.panel :deep(.el-descriptions__body) {
  background: transparent;
}
.panel :deep(.el-descriptions__cell) {
  background: rgba(255, 255, 255, 0.02) !important;
}

.coach-score-card {
  margin-top: 14px;
  padding: 14px 16px;
  border-radius: 12px;
  background: rgba(255, 91, 46, 0.06);
  border: 1px solid rgba(255, 91, 46, 0.18);
  display: flex;
  flex-direction: column;
  gap: 9px;
}
.csc-head {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #8a92a0;
  font-size: 13px;
}
.csc-head .gold {
  color: #ffb86b;
}
.csc-value {
  font-size: 24px;
  font-weight: 800;
  color: #ff8f6f;
  font-variant-numeric: tabular-nums;
}
.coach-score-card.is-gold .csc-value {
  color: #fbbf24;
}
.csc-total {
  color: #565f6e;
  font-size: 12px;
}
.csc-bar {
  height: 6px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.07);
  overflow: hidden;
}
.csc-bar i {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: linear-gradient(90deg, #a63c14, #ff5b2e, #ffb86b);
  transition: width 0.4s;
}
.csc-bar i.gold {
  background: linear-gradient(90deg, #d97706, #fbbf24, #fde68a);
}
.csc-hint {
  font-size: 11.5px;
  color: #667080;
}
.credit-chip {
  margin-top: 14px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border-radius: 10px;
  background: var(--sf-accent-soft);
  color: var(--sf-accent);
  font-size: 13px;
}
.credit-chip b {
  font-size: 15px;
}

/* ===== 深色主题统一覆写 ===== */
.profile-page .panel {
  background: #16191f;
  border-color: rgba(255, 255, 255, 0.06);
}
.panel :deep(.el-descriptions__label.is-bordered-label) {
  background: rgba(255, 255, 255, 0.04);
}
.panel :deep(.el-descriptions__cell) {
  border-color: rgba(255, 255, 255, 0.08) !important;
}

:deep(.el-dialog) {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.08);
}
:deep(.el-dialog__title) {
  color: #f2f4f7;
}
:deep(.el-dialog__footer .el-button:not(.el-button--primary)) {
  color: #aab2bf;
}
:deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: none;
}
:deep(.el-input__inner) {
  color: #f2f4f7;
}
:deep(.el-input__inner::placeholder) {
  color: #565f6e;
}
:deep(.el-form-item__label) {
  color: #aab2bf;
}
:deep(.el-button) {
  --el-button-bg-color: #16191f;
  --el-button-border-color: rgba(255, 255, 255, 0.16);
  --el-button-text-color: #e8eaee;
  --el-button-hover-bg-color: #1d2129;
  --el-button-hover-border-color: rgba(255, 255, 255, 0.28);
}
:deep(.el-button--primary) {
  --el-button-bg-color: var(--sf-accent);
  --el-button-border-color: var(--sf-accent);
  --el-button-text-color: #fff;
  --el-button-hover-bg-color: var(--sf-accent-hover);
  --el-button-hover-border-color: var(--sf-accent-hover);
}
.poll-spinner {
  border-color: rgba(255, 255, 255, 0.12);
}
.tier-bonus.none {
  background: #4d5563;
}
</style>
