<script setup lang="ts">
import { ref, onMounted, watch, computed } from 'vue'
import { X, MapPin, Users, Clock3, Check, ArrowRight } from 'lucide-vue-next'
import type { Booking, Court, Venue, Slot } from '../types'
import { hourText, localDate, bookingPurposes, venueLocation } from '../types'
import { request } from '../api'
import { notify, user } from '../state'
const canBook = computed(() => user.value?.role === 'STUDENT')
const props = defineProps<{
  venue: Venue
  previousBooking?: Pick<Booking, 'participants' | 'purpose' | 'durationHours' | 'courtId'>
}>()
const emit = defineEmits<{ close: []; booked: [] }>()
const courts = ref<Court[]>([])
const courtId = ref<number | null>(null)
const loadingCourts = ref(true)
const courtError = ref('')
const dialog = ref<HTMLDialogElement>(),
  date = ref(localDate()),
  hour = ref<number | null>(null),
  participants = ref(
    props.previousBooking && props.previousBooking.participants <= props.venue.capacity
      ? props.previousBooking.participants
      : 1,
  ),
  purpose = ref(
    props.previousBooking && bookingPurposes.includes(props.previousBooking.purpose)
      ? props.previousBooking.purpose
      : '',
  ),
  durationHours = ref(
    props.previousBooking?.durationHours === 2 && props.venue.closeHour - props.venue.openHour >= 2 ? 2 : 1,
  ),
  slots = ref<Slot[]>([]),
  loading = ref(true),
  busy = ref(false),
  slotError = ref(''),
  submitError = ref('')
const maxDate = computed(() => {
  const d = new Date(`${localDate()}T12:00:00+08:00`)
  d.setDate(d.getDate() + 14)
  return localDate(d)
})
const displayedSlots = computed(() =>
  slots.value.filter((s) => !canBook.value || s.hour + durationHours.value <= props.venue.closeHour),
)
const canSubmit = computed(
  () =>
    canBook.value &&
    props.venue.enabled &&
    !loading.value && !loadingCourts.value && !courtError.value &&
    !busy.value &&
    hour.value !== null &&
    selectable(hour.value),
)
let loadId = 0
async function loadSlots() {
  const id = ++loadId
  const selectedDate = date.value
  loading.value = Boolean(selectedDate)
  slotError.value = ''
  slots.value = []
  hour.value = null
  if (!selectedDate) return

  try {
    const courtQuery = courtId.value === null ? '' : `&courtId=${courtId.value}`
    const result = await request<Slot[]>(`/api/venues/${props.venue.id}/slots?date=${selectedDate}${courtQuery}`)
    if (id === loadId) slots.value = result
  } catch (e) {
    if (id === loadId) slotError.value = (e as Error).message
  } finally {
    if (id === loadId) loading.value = false
  }
}
watch(
  [date, courtId],
  () => {
    submitError.value = ''
    if (!loadingCourts.value && !courtError.value) void loadSlots()
  },
  { flush: 'sync' },
)
watch(durationHours, () => {
  hour.value = null
})
function selectable(start: number) {
  return Array.from({ length: durationHours.value }, (_, index) => start + index).every((h) =>
    slots.value.some((s) => s.hour === h && s.status === 'AVAILABLE'),
  )
}
function label(s: Slot) {
  if (!canBook.value || s.status !== 'AVAILABLE') return slotLabel[s.status]
  return selectable(s.hour) ? '可预约' : '连续时段不足'
}
async function loadCourts() {
  loadingCourts.value = true
  courtError.value = ''
  try {
    courts.value = await request<Court[]>(`/api/venues/${props.venue.id}/courts`)
    courtId.value = courts.value.find(court => court.id === props.previousBooking?.courtId && court.enabled)?.id
      ?? courts.value.find(court => court.enabled)?.id ?? courts.value[0]?.id ?? null
  } catch (e) {
    courtError.value = (e as Error).message
    loading.value = false
  } finally {
    loadingCourts.value = false
  }
  if (!courtError.value) await loadSlots()
}
onMounted(() => {
  dialog.value?.showModal()
  void loadCourts()
})
function close() {
  if (!busy.value) emit('close')
}
async function submit() {
  if (!canSubmit.value) return
  busy.value = true
  submitError.value = ''
  try {
    await request('/api/bookings', {
      method: 'POST',
      body: JSON.stringify({
        venueId: props.venue.id,
        courtId: courtId.value,
        date: date.value,
        startHour: hour.value,
        durationHours: durationHours.value,
        participants: participants.value,
        purpose: purpose.value,
      }),
    })
    notify('预约已提交，等待管理员审核')
    emit('booked')
    emit('close')
  } catch (e) {
    submitError.value = (e as Error).message
    await loadSlots()
  } finally {
    busy.value = false
  }
}
const slotLabel = { AVAILABLE: '可预约', BUSY: '已占用', EXPIRED: '已过时', CLOSED: '未开放' }
</script>
<template>
  <dialog ref="dialog" class="booking-dialog" @cancel.prevent="close" @click.self="close">
    <div class="modal-header">
      <div>
        <h2>{{ canBook ? '预约场馆' : '场馆时段' }}</h2>
      </div>
      <button class="icon-button" aria-label="关闭预约窗口" :disabled="busy" @click="close">
        <X :size="21" />
      </button>
    </div>
    <div class="modal-venue">
      <div>
        <h3>{{ venue.name }}</h3>
        <p><MapPin :size="13" />{{ venueLocation(venue) }}</p>
        <p>
          <Users :size="13" />最多 {{ venue.capacity }} 人<span>·</span><Clock3 :size="13" />{{
            hourText(venue.openHour)
          }}–{{ hourText(venue.closeHour) }}
        </p>
      </div>
    </div>
    <p class="venue-description">{{ venue.description }}</p>
    <form :aria-busy="busy" @submit.prevent="submit">
      <label v-if="!courtError && courts.length" class="form-field">
        选择场地
        <select v-model.number="courtId" :disabled="busy || loadingCourts">
          <option v-for="court in courts" :key="court.id" :value="court.id">
            {{ court.name }}{{ court.enabled ? '' : '（暂停预约）' }}
          </option>
        </select>
      </label>
      <label class="form-field"
        >选择日期<input
          v-model="date"
          type="date"
          :min="localDate()"
          :max="maxDate"
          :disabled="busy"
          required
      /></label>
      <label v-if="canBook" class="form-field"
        >预约时长
        <select v-model.number="durationHours" :disabled="busy">
          <option :value="1">1 小时</option>
          <option :value="2">2 小时</option>
        </select>
      </label>
      <div class="field-heading">
        <span>{{ canBook ? '选择时段' : '时段状态' }}</span
        ><span
          ><i class="legend-square"></i>{{ canBook ? `连续 ${durationHours} 小时` : '每格 1 小时' }}</span
        >
      </div>
      <div v-if="courtError">
        <p class="form-error" role="alert">{{ courtError }}</p>
        <button type="button" class="button secondary" @click="loadCourts">重试加载场地</button>
      </div>
      <div v-else-if="loading || loadingCourts" class="inline-loading">正在查询可用时段…</div>
      <div v-else-if="slotError">
        <p class="form-error" role="alert">{{ slotError }}</p>
        <button type="button" class="button secondary" :disabled="busy" @click="loadSlots">重试查询时段</button>
      </div>
      <div v-else-if="date" class="slots-grid">
        <button
          v-for="s in displayedSlots"
          :key="s.hour"
          type="button"
          class="slot"
          :class="{
            selected: hour === s.hour,
            readonly: !canBook,
            available: s.status === 'AVAILABLE' && (!canBook || selectable(s.hour)),
          }"
          :disabled="!canBook || !selectable(s.hour) || busy"
          :aria-pressed="hour === s.hour"
          @click="hour = s.hour"
        >
          <strong>{{ hourText(s.hour) }}–{{ hourText(s.hour + (canBook ? durationHours : 1)) }}</strong
          ><span><Check v-if="hour === s.hour" :size="12" />{{ label(s) }}</span>
        </button>
      </div>
      <div v-if="canBook" class="booking-form-row">
        <label class="form-field"
          >参与人数<input
            v-model.number="participants"
            type="number"
            min="1"
            :max="venue.capacity"
            :disabled="busy"
            required /></label
        ><label class="form-field"
          >预约用途<select v-model="purpose" :disabled="busy" required>
            <option disabled value="">请选择用途</option>
            <option v-for="item in bookingPurposes" :key="item" :value="item">{{ item }}</option>
          </select></label
        >
      </div>
      <p v-if="submitError" class="form-error" role="alert">{{ submitError }}</p>
      <div v-if="canBook" class="booking-rules">
        可提前 14 天预约；待审核申请也会占用时段。<br />审核通过后，可在开始前 15 分钟至时段结束前签到。
      </div>
      <div class="modal-footer">
        <button type="button" class="button secondary" :disabled="busy" @click="close">
          {{ canBook ? '取消' : '关闭' }}</button
        ><button
          v-if="canBook"
          class="button primary"
          :disabled="!canSubmit"
        >
          {{ busy ? '正在提交…' : '确认预约' }}<ArrowRight :size="16" />
        </button>
      </div>
    </form>
  </dialog>
</template>
