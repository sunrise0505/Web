<script setup lang="ts">
defineProps<{ page: number; totalPages: number; totalElements: number; busy?: boolean }>()
defineEmits<{ change: [page: number] }>()
</script>

<template>
  <div v-if="totalPages > 1" class="community-pagination" aria-label="分页">
    <span class="muted">共 {{ totalElements }} 条 · 第 {{ page + 1 }} / {{ totalPages }} 页</span>
    <div class="community-actions">
      <button class="button secondary" :disabled="busy || page === 0" @click="$emit('change', page - 1)">上一页</button>
      <button class="button secondary" :disabled="busy || page + 1 >= totalPages" @click="$emit('change', page + 1)">下一页</button>
    </div>
  </div>
</template>
