<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { Clock3, X } from 'lucide-vue-next'
import { bookingPlace } from '../courts'
import { request } from '../api'
import { hourText, statusLabels } from '../types'
import type { Booking, BookingEvent } from '../types'

const props = defineProps<{ booking: Booking }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLDialogElement>()
const events = ref<BookingEvent[]>()
const error = ref('')
const controller = new AbortController()
const actions: Record<BookingEvent['action'], string> = {
  create: '提交预约',
  approve: '审核通过',
  reject: '审核拒绝',
  cancel: '取消预约',
  'check-in': '完成签到',
}

onMounted(async () => {
  dialog.value?.showModal()
  try {
    events.value = await request<BookingEvent[]>(`/api/bookings/${props.booking.id}/events`, { signal: controller.signal })
  } catch (e) {
    if (!controller.signal.aborted) error.value = (e as Error).message
  }
})
onUnmounted(() => controller.abort())
</script>

<template>
  <dialog ref="dialog" class="confirm-dialog booking-history" aria-labelledby="history-title" @close="emit('close')">
    <div class="booking-history-content">
      <div class="booking-history-heading">
        <div>
          <h2 id="history-title">预约流程</h2>
          <p>{{ bookingPlace(booking) }} · 预约 #{{ booking.id }}</p>
        </div>
        <button type="button" class="icon-button" aria-label="关闭预约流程" @click="dialog?.close()"><X :size="20" /></button>
      </div>
      <dl class="booking-history-details">
        <div><dt>预约人</dt><dd>{{ booking.userName }}</dd></div>
        <div><dt>时段</dt><dd>{{ booking.date }} {{ hourText(booking.startHour) }}–{{ hourText(booking.startHour + booking.durationHours) }}</dd></div>
        <div><dt>当前状态</dt><dd>{{ statusLabels[booking.status] }}</dd></div>
      </dl>
      <p v-if="error" role="alert" class="form-error">{{ error }}</p>
      <p v-else-if="!events" role="status">正在读取操作记录…</p>
      <p v-else-if="!events.length" class="muted">这条预约在启用操作记录功能前创建，暂无操作记录。</p>
      <ol v-else class="booking-event-list">
        <li v-for="event in events" :key="event.id">
          <Clock3 :size="17" aria-hidden="true" />
          <div>
            <strong>{{ actions[event.action] }}</strong>
            <span>{{ event.actorName }}</span>
          </div>
          <time :datetime="event.createdAt">{{ event.createdAt.replace('T', ' ').slice(0, 16) }}</time>
        </li>
      </ol>
    </div>
  </dialog>
</template>
