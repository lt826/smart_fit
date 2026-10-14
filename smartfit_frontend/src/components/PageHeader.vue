<script setup>
// 内容页统一页头:以后所有业务页面用 <PageHeader> 开头,保持全站版式一致
// dark 用于深色驾驶舱风页面(如资源浏览页)
defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  dark: { type: Boolean, default: false },
})
</script>

<template>
  <div class="page-header" :class="{ dark }">
    <div class="page-header-text">
      <h2 class="page-header-title">{{ title }}</h2>
      <p v-if="subtitle" class="page-header-subtitle">{{ subtitle }}</p>
    </div>
    <div class="page-header-extra">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.page-header-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--sf-ink);
  letter-spacing: 0.5px;
}

.page-header-subtitle {
  margin-top: 4px;
  font-size: 13px;
  color: var(--sf-text-3);
}

.page-header.dark .page-header-title {
  color: #f2f4f7;
}

.page-header.dark .page-header-subtitle {
  color: #7a8494;
}

.page-header-extra {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
