<script setup lang="ts">
import { ref, onMounted, watch, computed } from 'vue'
import { X, MapPin, Users, Clock3, Check, ArrowRight } from 'lucide-vue-next'
import type { Booking, Court, Venue, Slot } from '../types'
import { courtLabel, numberedSport, timeOptions, type CourtSchedule } from '../courts'
import { hourText, localDate, bookingPurposes, venueLocation } from '../types'
import { request } from '../api'
import { notify, user } from '../state'
const canBook = computed(() => user.value?.role === 'STUDENT')
const props = defineProps<{
  venue: Venue
  previousBooking?: Pick<Booking, 'participants' | 'purpose' | 'durationHours' | 'courtId'>
}>()
const emit = defineEmits<{ close: []; booked: [] }>()
const schedules = ref<CourtSchedule[]>([])
const courtId = ref<number | null>(null)
const showCourts = computed(() => numberedSport(props.venue.category) && schedules.value.length > 1)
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
  loading = ref(true),
  busy = ref(false),
  slotError = ref(''),
  submitError = ref('')
const maxDate = computed(() => {
  const d = new Date(`${localDate()}T12:00:00+08:00`)
  d.setDate(d.getDate() + 14)
  return localDate(d)
})
const displayedSlots = computed(() => {
  const courts = !canBook.value && showCourts.value
    ? schedules.value.filter(c => c.id === courtId.value)
    : schedules.value
  return timeOptions(courts, canBook.value ? durationHours.value : 1, props.venue.closeHour)
})
const selectedSlot = computed(() => displayedSlots.value.find(s => s.hour === hour.value))
const selectedCourt = computed(() => selectedSlot.value?.free.find(c => c.id === courtId.value))
const canSubmit = computed(() =>
  canBook.value && props.venue.enabled && !loading.value && !slotError.value &&
  !busy.value && !!selectedCourt.value,
)
function chooseHour(slot: (typeof displayedSlots.value)[number]) {
  const preferred = slot.free.find(c => c.id === (courtId.value ?? props.previousBooking?.courtId))
  hour.value = slot.hour
  courtId.value = preferred?.id ?? (showCourts.value ? null : slot.free[0]?.id ?? null)
}

let loadId = 0
async function loadSlots() {
  const id = ++loadId
  const selectedDate = date.value
  loading.value = Boolean(selectedDate)
  slotError.value = ''
  schedules.value = []
  hour.value = null
  if (canBook.value) courtId.value = null
  if (!selectedDate) return

  try {
    const path = `/api/venues/${props.venue.id}`
    const courts = await request<Court[]>(`${path}/courts`)
    if (id !== loadId) return
    // 旧场馆可能还没有场地记录，此时由后端在首次预约时创建默认场地。
    const availableCourts = courts.length ? courts : [{ id: null, name: '默认场地', enabled: true }]
    const result = await Promise.all(availableCourts.map(async c => {
      const query = c.id === null ? '' : `&courtId=${c.id}`
      const slots = await request<Slot[]>(`${path}/slots?date=${selectedDate}${query}`)
      return { id: c.id, name: courtLabel(c.name, props.venue.category), enabled: c.enabled, slots }
    }))
    if (id !== loadId) return
    schedules.value = result
    if (!canBook.value && !result.some(c => c.id === courtId.value)) {
      courtId.value = result.find(c => c.enabled)?.id ?? result[0].id
    }
  } catch (e) {
    if (id === loadId) slotError.value = (e as Error).message
  } finally {
    if (id === loadId) loading.value = false
  }
}
watch(date, () => {
  submitError.value = ''
  void loadSlots()
}, { flush: 'sync' })
watch(durationHours, () => {
  hour.value = null
  courtId.value = null
  submitError.value = ''
})
onMounted(() => {
  dialog.value?.showModal()
  void loadSlots()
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
const slotLabel = { AVAILABLE: '可预约', BUSY: '已预约', EXPIRED: '已过时', CLOSED: '未开放' }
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
      <div class="booking-schedule">
        <label class="form-field">选择日期
          <input v-model="date" type="date" :min="localDate()" :max="maxDate" :disabled="busy" required />
        </label>
        <label v-if="canBook" class="form-field">预约时长
          <select v-model.number="durationHours" :disabled="busy">
            <option :value="1">1 小时</option>
            <option :value="2">2 小时</option>
          </select>
        </label>
        <label v-else-if="showCourts" class="form-field">查看场地
          <select v-model.number="courtId">
            <option v-for="court in schedules" :key="court.id ?? 0" :value="court.id">
              {{ court.name }}{{ court.enabled ? '' : '（暂停预约）' }}
            </option>
          </select>
        </label>
      </div>
      <div class="field-heading">
        <span>{{ canBook ? '选择时段' : '时段状态' }}</span>
        <span v-if="canBook && showCourts">选好时段后选择场地</span>
        <span v-else>{{ canBook ? `连续 ${durationHours} 小时` : '每格 1 小时' }}</span>
      </div>
      <div v-if="loading" class="inline-loading">正在查询可用时段…</div>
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
          :class="{ selected: hour === s.hour, readonly: !canBook, available: s.free.length > 0 }"
          :disabled="!canBook || !s.free.length || busy"
          :aria-pressed="hour === s.hour"
          @click="chooseHour(s)"
        >
          <strong>{{ hourText(s.hour) }}–{{ hourText(s.hour + (canBook ? durationHours : 1)) }}</strong>
          <span>
            <Check v-if="hour === s.hour" :size="12" />
            <template v-if="canBook && showCourts && s.free.length">余 {{ s.free.length }} 块</template>
            <template v-else-if="canBook && showCourts && s.status === 'BUSY'">已约满</template>
            <template v-else>{{ slotLabel[s.status] }}</template>
          </span>
        </button>
      </div>
      <div v-if="canBook && showCourts && selectedSlot" role="group" aria-labelledby="court-heading">
        <div class="field-heading">
          <span id="court-heading">选择场地</span>
          <span>{{ hourText(selectedSlot.hour) }}–{{ hourText(selectedSlot.hour + durationHours) }}</span>
        </div>
        <div class="court-grid">
          <button
            v-for="court in selectedSlot.choices"
            :key="court.id ?? 0"
            type="button"
            class="slot"
            :class="{ selected: court.id === courtId }"
            :disabled="busy || court.status !== 'AVAILABLE'"
            :aria-pressed="court.id === courtId"
            @click="courtId = court.id"
          >
            <strong>{{ court.name }}</strong>
            <span><Check v-if="court.id === courtId" :size="12" />{{ court.id === courtId ? '已选' : slotLabel[court.status] }}</span>
          </button>
        </div>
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

<style scoped>
.booking-schedule,
.court-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.booking-dialog .field-heading > span:last-child {
  color: var(--muted);
  font-size: 11px;
}
.booking-schedule .form-field:only-child {
  grid-column: 1 / -1;
}
.booking-schedule input,
.booking-schedule select {
  min-width: 0;
}
.court-grid {
  margin-bottom: 18px;
}
.booking-dialog .slot:not(:disabled, .selected) {
  background: var(--surface);
  color: var(--ink);
  border-color: var(--line);
}
.booking-dialog .slot.selected {
  box-shadow: 0 0 0 1px var(--green);
}
.booking-dialog .slot:not(:disabled):hover {
  border-color: var(--green);
}
.booking-dialog .slot:not(:disabled, .selected) span {
  color: var(--campus-open);
}
.booking-dialog .slot:disabled:not(.available),
.booking-dialog .slot:disabled:not(.available) span {
  color: var(--faint);
}
.court-grid .slot strong {
  font-size: 13px;
  overflow-wrap: anywhere;
}
.booking-dialog .slot span {
  font-size: 11px;
}
@media (min-width: 540px) {
  .court-grid {
    grid-template-columns: repeat(auto-fit, minmax(105px, 1fr));
  }
  .slots-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}
@media (max-width: 420px) {
  .booking-schedule {
    grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr);
  }
}
</style>
