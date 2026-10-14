<script setup>
const exportingBk = ref(false)
async function onExportBookings() {
  exportingBk.value = true
  try {
    const blob = await exportBookings()
    saveBlob(blob, `预约流水_${new Date().toISOString().slice(0, 10)}.xlsx`)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  } finally {
    exportingBk.value = false
  }
}

import { onMounted, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import BaseChart from '@/components/BaseChart.vue'
import { getCoachRank, getHourlyHeat, getOverview, getResourceRank, getTrend } from '@/api/stats'
import { ElMessage } from 'element-plus'
import { exportBookings } from '@/api/admin'
import { saveBlob } from '@/api/download'

const loading = ref(true)
const overview = ref({})
const trend = ref([])
const heat = ref([])
const coachRank = ref([])
const resourceRank = ref([])

const typeText = { group: '团课', pt: '私教', venue: '场地' }

const AXIS = {
  axisTick: { show: false },
  axisLine: { lineStyle: { color: 'rgba(255,255,255,0.12)' } },
  axisLabel: { color: '#7a8494' },
}
const SPLIT = { splitLine: { lineStyle: { color: 'rgba(255,255,255,0.05)' } } }

const trendOption = ref({})
const heatOption = ref({})

function buildTrend() {
  trendOption.value = {
    grid: { top: 36, left: 8, right: 16, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', backgroundColor: '#1d2129', borderColor: 'rgba(255,255,255,0.1)', textStyle: { color: '#d6dae1' } },
    legend: { top: 4, right: 8, textStyle: { color: '#8a92a0' }, icon: 'roundRect', itemWidth: 12, itemHeight: 4 },
    xAxis: { type: 'category', boundaryGap: false, data: trend.value.map(d => d.date), ...AXIS },
    yAxis: { type: 'value', ...SPLIT, axisLabel: { color: '#7a8494' }, minInterval: 1 },
    series: [
      {
        name: '预约量', type: 'line', smooth: true, showSymbol: false,
        data: trend.value.map(d => d.bookings),
        lineStyle: { width: 2.5, color: '#ff5b2e' }, itemStyle: { color: '#ff5b2e' },
        areaStyle: { color: { type: 'linear', x: 0, y: 0, x2: 0, y2: 1, colorStops: [
          { offset: 0, color: 'rgba(255,91,46,0.3)' }, { offset: 1, color: 'rgba(255,91,46,0.02)' }] } },
      },
      {
        name: '核销量', type: 'line', smooth: true, showSymbol: false,
        data: trend.value.map(d => d.completed),
        lineStyle: { width: 2, color: '#3ec8b0' }, itemStyle: { color: '#3ec8b0' },
      },
    ],
  }
}

function buildHeat() {
  heatOption.value = {
    grid: { top: 30, left: 8, right: 16, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' }, backgroundColor: '#1d2129', borderColor: 'rgba(255,255,255,0.1)', textStyle: { color: '#d6dae1' } },
    xAxis: { type: 'category', data: heat.value.map(h => h.range), ...AXIS },
    yAxis: { type: 'value', ...SPLIT, axisLabel: { color: '#7a8494' }, minInterval: 1 },
    series: [{
      type: 'bar', data: heat.value.map(h => h.count), barWidth: '44%',
      itemStyle: { borderRadius: [5, 5, 0, 0], color: { type: 'linear', x: 0, y: 0, x2: 0, y2: 1, colorStops: [
        { offset: 0, color: '#ffb86b' }, { offset: 1, color: '#ff5b2e' }] } },
      label: { show: true, position: 'top', color: '#5c6a7e', fontWeight: 600 },
    }],
  }
}

onMounted(async () => {
  try {
    const [ov, tr, ht, cr, rr] = await Promise.all([
      getOverview(), getTrend(14), getHourlyHeat(), getCoachRank(), getResourceRank(),
    ])
    overview.value = ov
    trend.value = tr
    heat.value = ht
    coachRank.value = cr
    resourceRank.value = rr
    buildTrend()
    buildHeat()
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="stats-page" v-loading="loading">
    <PageHeader dark title="数据统计" subtitle="资源利用率、教练评分、爽约率与营收的运营全景" />
      <div class="export-bar">
        <el-button plain size="small" :loading="exportingBk" @click="onExportBookings">
          导出预约流水Excel
        </el-button>
      </div>

    <section class="metric-grid">
      <div class="metric">
        <span class="m-label">累计预约</span>
        <b class="m-value">{{ overview.totalBookings ?? '—' }}</b>
        <span class="m-sub">今日 +{{ overview.todayBookings ?? 0 }}</span>
      </div>
      <div class="metric">
        <span class="m-label">在册会员</span>
        <b class="m-value">{{ overview.totalMembers ?? '—' }}</b>
        <span class="m-sub">认证教练 {{ overview.totalCoaches ?? '—' }} 人</span>
      </div>
      <div class="metric">
        <span class="m-label">本月营收</span>
        <b class="m-value">￥{{ Number(overview.monthRevenue ?? 0).toFixed(0) }}</b>
        <span class="m-sub">充值 + 消费流水</span>
      </div>
      <div class="metric">
        <span class="m-label">核销率 / 爽约率</span>
        <b class="m-value">{{ overview.checkinRate ?? '—' }}% <i>/ {{ overview.noshowRate ?? '—' }}%</i></b>
        <span class="m-sub">已完成 vs 爽约</span>
      </div>
      <div class="metric">
        <span class="m-label">场馆利用率</span>
        <b class="m-value">{{ overview.utilization ?? '—' }}%</b>
        <span class="m-sub">未来7天 booked / capacity</span>
      </div>
    </section>

    <section class="chart-row">
      <div class="card">
        <div class="card-head"><span class="t">近14天预约与核销趋势</span></div>
        <BaseChart :option="trendOption" height="280px" />
      </div>
      <div class="card">
        <div class="card-head"><span class="t">时段热度分布</span><span class="hint">近30天各时段预约量</span></div>
        <BaseChart :option="heatOption" height="280px" />
      </div>
    </section>

    <section class="chart-row">
      <div class="card">
        <div class="card-head"><span class="t">教练评分与工作量</span></div>
        <el-table :data="coachRank" style="width: 100%">
          <el-table-column label="教练" min-width="130">
            <template #default="{ row }">
              <b class="c-name">{{ row.name }}</b>
              <el-tag v-if="row.tier === 1" type="warning" effect="plain" size="small" round style="margin-left: 6px">金牌</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="评分" width="90">
            <template #default="{ row }">
              <span class="c-score">{{ row.avgScore || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="评价数" width="90" prop="reviewCount" />
          <el-table-column label="核销人次" width="100" prop="sessions" />
        </el-table>
      </div>
      <div class="card">
        <div class="card-head"><span class="t">课程与场地热度榜</span><span class="hint">按有效预约量</span></div>
        <ul class="rank-list">
          <li v-for="(r, i) in resourceRank.slice(0, 8)" :key="r.resourceId" class="rank-item">
            <span class="rank-no">{{ String(i + 1).padStart(2, '0') }}</span>
            <div class="rank-body">
              <div class="line">
                <b>{{ r.name }}</b>
                <span class="count">{{ r.count }} 单</span>
              </div>
              <div class="bar"><i :style="{ width: Math.min(100, r.count * 10) + '%' }" /></div>
            </div>
            <el-tag :type="r.type === 'group' ? 'danger' : r.type === 'pt' ? 'warning' : 'info'" effect="plain" size="small" round>
              {{ typeText[r.type] || r.type }}
            </el-tag>
          </li>
        </ul>
      </div>
    </section>
  </div>
</template>

<style scoped>
.stats-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.metric-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  margin-bottom: 14px;
}

.metric {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.m-label { font-size: 12px; color: #7a8494; }
.m-value { font-size: 24px; font-weight: 800; color: #f2f4f7; }
.m-value i { font-style: normal; font-size: 14px; color: #8a92a0; }
.m-sub { font-size: 11.5px; color: #565f6e; }

.chart-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
  margin-bottom: 14px;
}

.card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 16px 18px;
}

.card-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.t { font-size: 14px; font-weight: 700; color: #e8eaee; }
.hint { font-size: 12px; color: #667080; }

.c-name { color: #e8eaee; font-size: 13.5px; }
.c-score { color: #ffb86b; font-weight: 700; }

.rank-list { list-style: none; margin: 0; padding: 0; }

.rank-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 2px;
  border-bottom: 1px dashed rgba(255, 255, 255, 0.06);
}
.rank-item:last-child { border-bottom: none; }

.rank-no {
  font-size: 15px;
  font-weight: 800;
  color: #3a414d;
  font-family: var(--sf-display-font);
  width: 24px;
  flex-shrink: 0;
}

.rank-body { flex: 1; min-width: 0; }
.line { display: flex; justify-content: space-between; margin-bottom: 5px; }
.line b { font-size: 13px; color: #d6dae1; }
.count { font-size: 11.5px; color: #667080; }
.bar { height: 4px; border-radius: 2px; background: rgba(255, 255, 255, 0.07); overflow: hidden; }
.bar i { display: block; height: 100%; border-radius: 2px; background: linear-gradient(90deg, #a63c14, #ff5b2e, #ffb86b); }

.card :deep(.el-table) {
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(255, 255, 255, 0.04);
  --el-table-border-color: rgba(255, 255, 255, 0.08);
  --el-table-text-color: #aab2bf;
  --el-table-header-text-color: #7a8494;
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}

@media (max-width: 1100px) {
  .metric-grid { grid-template-columns: repeat(2, 1fr); }
  .chart-row { grid-template-columns: 1fr; }
}
</style>
