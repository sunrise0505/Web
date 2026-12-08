<script setup lang="ts">
withDefaults(
  defineProps<{
    /** 文本占位行数 */
    rows?: number
    /** 是否在下方追加一块图表占位 */
    chart?: boolean
    label?: string
  }>(),
  { rows: 3, chart: false, label: '正在加载…' },
)

const widths = ['100%', '86%', '94%', '72%', '90%', '80%']
</script>

<template>
  <div class="skeleton-panel" role="status" aria-live="polite">
    <span class="sr-only">{{ label }}</span>
    <div class="skeleton skeleton-title" aria-hidden="true"></div>
    <div
      v-for="row in rows"
      :key="row"
      class="skeleton skeleton-text"
      :style="{ width: widths[(row - 1) % widths.length] }"
      aria-hidden="true"
    ></div>
    <div v-if="chart" class="skeleton skeleton-block" aria-hidden="true"></div>
  </div>
</template>

<style scoped>
.skeleton-panel {
  display: grid;
  gap: 4px;
  padding: 23px;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--surface);
}
</style>
