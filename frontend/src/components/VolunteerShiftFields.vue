<script lang="ts">
export function newShift() {
  return { startsAt: '', endsAt: '', capacity: 5 as number | '', creditMinutes: '' as number | '' }
}

type Draft = ReturnType<typeof newShift>

function duration(shift: Draft) {
  const start = Date.parse(shift.startsAt + '+08:00')
  const end = Date.parse(shift.endsAt + '+08:00')
  return (end - start) / 60000
}

export function shiftError(shift: Draft) {
  if (!shift.startsAt || !shift.endsAt) return ''
  if (Date.parse(shift.startsAt + '+08:00') <= Date.now()) return '开始时间须晚于当前时间'
  const minutes = duration(shift)
  if (minutes < 1) return '结束时间必须晚于开始时间'
  if (minutes > 1440) return '单个班次不能超过 24 小时'
  if (shift.creditMinutes !== '' && (!Number.isInteger(shift.creditMinutes) || shift.creditMinutes < 1 || shift.creditMinutes > minutes)) {
    return `可获志愿时长须为 1 至 ${minutes} 分钟的整数`
  }
  if (shift.capacity !== '' && (!Number.isInteger(shift.capacity) || shift.capacity < 1 || shift.capacity > 200)) {
    return '招募人数须为 1 至 200 的整数'
  }
  return ''
}
</script>

<script setup lang="ts">
import { computed, watch } from 'vue'

const draft = defineModel<Draft>({ required: true })
const minutes = computed(() => duration(draft.value))
const error = computed(() => shiftError(draft.value))

// 用户手动调低过时长后，再改时间不会覆盖所填数值。
watch(minutes, (next, previous) => {
  if (draft.value.creditMinutes === '' || draft.value.creditMinutes === previous) {
    draft.value.creditMinutes = next >= 1 && next <= 1440 ? next : ''
  }
})
</script>

<template>
  <div class="service-form-grid shift-fields">
    <label class="form-field">开始时间<input v-model="draft.startsAt" type="datetime-local" required /></label>
    <label class="form-field">结束时间<input v-model="draft.endsAt" type="datetime-local" required /></label>
    <label class="form-field">可获志愿时长（分钟）<input v-model.number="draft.creditMinutes" type="number" min="1" :max="minutes > 0 ? Math.min(minutes, 1440) : 1440" required /></label>
    <label class="form-field">招募人数<input v-model.number="draft.capacity" type="number" min="1" max="200" required /></label>
  </div>
  <p v-if="error" class="form-error" role="alert">{{ error }}</p>
</template>

<style scoped>
.shift-fields .form-field { min-width: 0; margin-bottom: 0; }
.shift-fields input { min-width: 0; width: 100%; }
@media (max-width: 620px) {
  .shift-fields { grid-template-columns: 1fr; gap: 12px; }
}
</style>
