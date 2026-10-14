<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CalendarPlus, Trash2, Users } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { cancelMySlot, clearEndedSlots, getMySlots, hideMySlot, publishSlot } from '@/api/coach'
import { getResources } from '@/api/resource'

const weekdayText = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
const statusText = { 0: '开放中', 1: '已满员', 2: '已取消', 3: '已结束' }
const statusTag = { 0: 'success', 1: 'warning', 2: 'info', 3: 'info' }
const typeText = { group: '团课', pt: '私教' }

const loading = ref(false)
const slots = ref([])
const mine = ref([])

/* 分组:未开始 / 历史(已结束+已取消) */
const upcoming = computed(() => slots.value.filter(s => s.status === 0 || s.status === 1))
const history = computed(() => slots.value.filter(s => s.status === 2 || s.status === 3))

async function load() {
  loading.value = true
  try {
    slots.value = await getMySlots()
  } finally {
    loading.value = false
  }
}

/* ===== 发布弹窗 ===== */
const dialogVisible = ref(false)
const submitting = ref(false)
const courseOptions = ref([])
const formRef = ref()
const form = reactive({
  resourceId: null,
  date: '',
  timeRange: null,
  capacity: 1,
  basePrice: 99,
})
const rules = {
  resourceId: [{ required: true, message: '请选择课程', trigger: 'change' }],
  date: [{ required: true, message: '请选择日期', trigger: 'change' }],
  timeRange: [{ required: true, message: '请选择时间段', trigger: 'change' }],
  capacity: [{ required: true, message: '请填写容量', trigger: 'blur' }],
  basePrice: [{ required: true, message: '请填写价格', trigger: 'blur' }],
}

async function openDialog() {
  dialogVisible.value = true
  if (!courseOptions.value.length) {
    // 教练只能从管理员维护的课程目录里选(团课/私教,排除场地),选课即管控
    const data = await getResources({ page: 1, size: 50 })
    courseOptions.value = data.records.filter(r => r.type !== 'venue' && r.status === 1)
  }
}

function submit() {
  formRef.value.validate(async valid => {
    if (!valid) return
    submitting.value = true
    try {
      await publishSlot({
        resourceId: form.resourceId,
        date: normDate(form.date),
        startTime: normTime(form.timeRange?.[0]),
        endTime: normTime(form.timeRange?.[1]),
        capacity: form.capacity,
        basePrice: form.basePrice,
      })
      ElMessage.success('发布成功，场次已上架')
      dialogVisible.value = false
      await load()
    } finally {
      submitting.value = false
    }
  })
}

/** 选择器可能返回Date对象,统一转成后端可解析的字符串 */
function normDate(v) {
  if (v instanceof Date) {
    return `${v.getFullYear()}-${String(v.getMonth() + 1).padStart(2, '0')}-${String(v.getDate()).padStart(2, '0')}`
  }
  return v
}
function normTime(v) {
  if (v instanceof Date) {
    return `${String(v.getHours()).padStart(2, '0')}:${String(v.getMinutes()).padStart(2, '0')}:${String(v.getSeconds()).padStart(2, '0')}`
  }
  return v
}

function onCancel(slot) {
  ElMessageBox.confirm(`确定取消 ${dateText(slot.startTime)} 的场次吗？`, '取消场次', {
    type: 'warning',
    confirmButtonText: '确定取消',
    cancelButtonText: '再想想',
  }).then(async () => {
    await cancelMySlot(slot.id)
    ElMessage.success('已取消')
    await load()
  }).catch(() => {})
}

function onClearHistory() {
  ElMessageBox.confirm('将清理全部已结束/已取消的历史场次（数据保留供统计）。', '清理历史场次', {
    type: 'warning',
    confirmButtonText: '清理',
    cancelButtonText: '取消',
  }).then(async () => {
    const n = await clearEndedSlots()
    ElMessage.success(`已清理 ${n} 条历史场次`)
    await load()
  }).catch(() => {})
}

function onHideSlot(slot) {
  ElMessageBox.confirm('删除后该场次不再显示（数据保留供统计）。', '删除历史场次', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  }).then(async () => {
    await hideMySlot(slot.id)
    ElMessage.success('已删除')
    await load()
  }).catch(() => {})
}

function dateText(iso) {
  const d = new Date(iso)
  return `${d.getMonth() + 1}月${d.getDate()}日 ${weekdayText[d.getDay()]}`
}
function timeRange(s) {
  return `${s.startTime.slice(11, 16)} - ${s.endTime.slice(11, 16)}`
}
function isFuture(s) {
  return new Date(s.endTime) > new Date() && s.status !== 2
}

onMounted(load)
</script>

<template>
  <div class="schedule-page">
    <PageHeader
      dark
      title="我的排班"
      subtitle="发布自己的可约场次，会员在课程与场地页即可预约"
    >
      <el-button type="primary" @click="openDialog">
        <CalendarPlus :size="14" style="margin-right: 5px" />
        发布课程
      </el-button>
    </PageHeader>

    <!-- 待开始 -->
    <div class="panel-dark">
      <div class="section-title">待开始（{{ upcoming.length }}）</div>
      <div v-if="!upcoming.length && !loading" class="empty">暂无待开始的场次，点击右上角「发布课程」安排一节吧</div>
      <div v-for="s in upcoming" :key="s.id" class="slot-row">
        <div class="slot-time">
          <b>{{ timeRange(s) }}</b>
          <span>{{ dateText(s.startTime) }}</span>
        </div>
        <div class="slot-course">
          <b>{{ s.resourceName }}</b>
          <span class="slot-type">{{ typeText[s.resourceType] }}</span>
        </div>
        <div class="slot-cap">
          <div class="cap-bar"><i :style="{ width: Math.round((s.bookedCount / s.capacity) * 100) + '%' }" /></div>
          <span><Users :size="12" :stroke-width="2" />{{ s.bookedCount }}/{{ s.capacity }}</span>
        </div>
        <span class="slot-price">￥{{ Number(s.basePrice).toFixed(0) }}</span>
        <el-tag :type="statusTag[s.status]" effect="dark" size="small" round>{{ statusText[s.status] }}</el-tag>
        <el-button size="small" plain type="danger" @click="onCancel(s)">取消</el-button>
      </div>
    </div>

    <!-- 历史 -->
    <div class="panel-dark" v-if="history.length">
      <div class="history-head">
        <div class="section-title">历史场次（{{ history.length }}）</div>
        <el-button size="small" text type="info" @click="onClearHistory">
          <Trash2 :size="13" style="margin-right: 4px" />清空历史
        </el-button>
      </div>
      <div v-for="s in history" :key="s.id" class="slot-row is-history">
        <div class="slot-time">
          <b>{{ timeRange(s) }}</b>
          <span>{{ dateText(s.startTime) }}</span>
        </div>
        <div class="slot-course">
          <b>{{ s.resourceName }}</b>
        </div>
        <span class="slot-price">￥{{ Number(s.basePrice).toFixed(0) }}</span>
        <el-tag :type="statusTag[s.status]" effect="plain" size="small" round>{{ statusText[s.status] }}</el-tag>
        <el-button size="small" text type="info" @click="onHideSlot(s)">删除</el-button>
      </div>
    </div>

    <!-- 发布弹窗 -->
    <el-dialog v-model="dialogVisible" title="发布课程" width="440px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="课程" prop="resourceId">
          <el-select v-model="form.resourceId" placeholder="选择课程（来自管理员维护的课程目录）" style="width: 100%">
            <el-option v-for="c in courseOptions" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期" prop="date">
          <el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" style="width: 100%" />
        </el-form-item>
        <el-form-item label="时间段" prop="timeRange">
          <el-time-picker v-model="form.timeRange" is-range value-format="HH:mm:ss" range-separator="至" start-placeholder="开始" end-placeholder="结束" style="width: 100%" />
        </el-form-item>
        <el-form-item label="容量（人）" prop="capacity">
          <el-input-number v-model="form.capacity" :min="1" :max="200" style="width: 100%" />
        </el-form-item>
        <el-form-item label="价格（￥）" prop="basePrice">
          <el-input-number v-model="form.basePrice" :min="0" :max="9999" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">发 布</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.schedule-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.panel-dark {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 20px;
  margin-bottom: 14px;
}

.section-title {
  font-size: 14px;
  font-weight: 700;
  color: #e8eaee;
  margin-bottom: 8px;
}

.history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.slot-row {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 11px 4px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.slot-row:last-child {
  border-bottom: none;
}
.slot-row.is-history {
  opacity: 0.6;
}

.slot-time {
  flex-shrink: 0;
  width: 150px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.slot-time b {
  font-size: 14px;
  color: #e8eaee;
  font-variant-numeric: tabular-nums;
}
.slot-time span {
  font-size: 11.5px;
  color: #667080;
}

.slot-course {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}
.slot-course b {
  font-size: 13.5px;
  color: #d6dae1;
  font-weight: 600;
}
.slot-type {
  font-size: 11px;
  color: #667080;
}

.slot-cap {
  flex-shrink: 0;
  width: 150px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.cap-bar {
  flex: 1;
  height: 4px;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.07);
  overflow: hidden;
}
.cap-bar i {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: linear-gradient(90deg, #a63c14, #ff5b2e, #ffb86b);
}
.slot-cap span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #8a92a0;
}

.slot-price {
  flex-shrink: 0;
  width: 70px;
  font-size: 15px;
  font-weight: 800;
  color: #ffb86b;
}

.empty {
  text-align: center;
  color: #667080;
  font-size: 13px;
  padding: 26px 0;
}
</style>
