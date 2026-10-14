<script setup>
import { onMounted, ref } from 'vue'
import { Star } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { getMyReviews } from '@/api/booking'

const loading = ref(false)
const list = ref([])

async function load() {
  loading.value = true
  try {
    list.value = await getMyReviews()
  } finally {
    loading.value = false
  }
}

function fmt(dt) {
  return dt ? dt.slice(0, 16).replace('T', ' ') : ''
}

onMounted(load)
</script>

<template>
  <div class="my-reviews-page">
    <PageHeader dark title="我的评价" subtitle="我发布过的课后评价" />

    <div v-loading="loading" class="review-list">
      <div v-if="!list.length && !loading" class="empty">还没有评价，完成课程后在「我的预约」里可以评分</div>

      <div v-for="r in list" :key="r.id" class="review-card">
        <div class="rv-head">
          <div class="rv-meta">
            <b>{{ r.resourceName }}</b>
            <span>{{ r.coachName ? r.coachName + ' · ' : '' }}{{ fmt(r.createdAt) }}</span>
          </div>
          <span class="rv-stars">
            <Star v-for="i in 5" :key="i" :size="14" :stroke-width="2" :class="{ on: i <= r.score }" />
          </span>
        </div>
        <p v-if="r.content" class="rv-content">{{ r.content }}</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.my-reviews-page {
  margin: -20px -22px -28px;
  padding: 20px 22px 28px;
  min-height: calc(100vh - 58px);
  background:
    radial-gradient(ellipse 700px 320px at 85% -5%, rgba(255, 91, 46, 0.09), transparent 65%),
    #0e1013;
}

.review-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 120px;
}

.review-card {
  background: #16191f;
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: var(--sf-radius);
  padding: 15px 18px;
}

.rv-head {
  display: flex;
  align-items: center;
  gap: 12px;
}
.rv-meta {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.rv-meta b { color: #e8eaee; font-size: 13.5px; }
.rv-meta span { font-size: 11.5px; color: #7a8494; }
.rv-stars { display: inline-flex; gap: 2px; color: #3a414d; }
.rv-stars .on { color: #ffb86b; }

.rv-content {
  margin: 10px 0 0;
  font-size: 13px;
  color: #aab2bf;
  line-height: 1.7;
}

.empty {
  text-align: center;
  color: #667080;
  padding: 48px 0;
  font-size: 13.5px;
}
</style>
