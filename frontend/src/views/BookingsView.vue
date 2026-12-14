<script setup lang="ts">
import { ref, onMounted, computed, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Search, ArrowUpRight, Download, RotateCcw } from 'lucide-vue-next'
import BookingModal from '../components/BookingModal.vue'
import BookingTable from '../components/BookingTable.vue'
import BookingHistory from '../components/BookingHistory.vue'
import { bookingCourtLabel } from '../courts'
import { request } from '../api'
import { notify, user } from '../state'
import { positiveId } from '../community'
import type { Booking, BookingStatus, Venue } from '../types'
import { hourText, localDate, statusLabels } from '../types'
const bookings = ref<Booking[]>([]),
  status = ref('ALL'),
  query = ref(''),
  loading = ref(true),
  error = ref(''),
  refreshError = ref('')
const repeatSelection = ref<{ venue: Venue; booking: Booking } | null>(null)
const historySelection = ref<Booking>()
const openingBooking = ref<number | null>(null)
const route = useRoute()
const linkedBooking = computed(() => positiveId(route.query.bookingId))
watch(linkedBooking, (id) => {
  if (id !== null) { status.value = 'ALL'; query.value = '' }
})
watch(
  () => route.query.status,
  (value) => {
    status.value = typeof value === 'string' && value in statusLabels ? value : 'ALL'
  },
  { immediate: true },
)
const filtered = computed(() =>
  bookings.value.filter(
    (b) =>
      linkedBooking.value !== null
        ? b.id === linkedBooking.value
        : (status.value === 'ALL' || b.status === status.value) &&
          `${b.venueName}${b.purpose}${b.userName}`.includes(query.value.trim()),
  ),
)
const tabs = computed(() => [
  { value: 'ALL', label: '全部预约' },
  ...Object.entries(statusLabels).map(([value, label]) => ({ value, label })),
])
async function load() {
  loading.value = true
  error.value = ''
  try {
    bookings.value = await request<Booking[]>('/api/bookings')
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}
onMounted(load)
let refreshVersion = 0
function updated(booking: Booking) {
  refreshVersion++
  bookings.value = bookings.value.map((b) => (b.id === booking.id ? booking : b))
}
async function refresh() {
  const version = ++refreshVersion
  try {
    const result = await request<Booking[]>('/api/bookings')
    if (version === refreshVersion) {
      bookings.value = result
      refreshError.value = ''
    }
  } catch (e) {
    if (version === refreshVersion) refreshError.value = (e as Error).message
  }
}

async function repeatBooking(booking: Booking) {
  if (openingBooking.value !== null || user.value?.role !== 'STUDENT') return
  const accountId = user.value.id
  openingBooking.value = booking.id
  try {
    const venues = await request<Venue[]>('/api/venues')
    if (user.value?.id !== accountId) return
    const venue = venues.find((item) => item.id === booking.venueId)
    if (!venue?.enabled) {
      notify('该场馆目前无法预约，请选择其他场馆', true)
      return
    }
    repeatSelection.value = { venue, booking }
  } catch (e) {
    notify((e as Error).message, true)
  } finally {
    openingBooking.value = null
  }
}

function csvCell(value: string | number) {
  const text = String(value)
  // Keep spreadsheet apps from interpreting user-entered text as a formula.
  const safe = /^[\t\r\n]|^\s*[=+\-@＝＋－＠]/u.test(text) ? `'${text}` : text
  return `"${safe.replaceAll('"', '""')}"`
}

function exportBookings() {
  if (user.value?.role !== 'ADMIN' || loading.value || error.value || !filtered.value.length) return
  const rows = [
    ['预约编号', '场馆', '场地', '位置', '预约人', '日期', '开始时间', '结束时间', '人数', '用途', '状态'],
    ...filtered.value.map((booking) => [
      booking.id,
      booking.venueName,
      bookingCourtLabel(booking),
      booking.location,
      booking.userName,
      booking.date,
      hourText(booking.startHour),
      hourText(booking.startHour + booking.durationHours),
      booking.participants,
      booking.purpose,
      statusLabels[booking.status],
    ]),
  ]
  const csv = rows.map((row) => row.map(csvCell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob(['\uFEFF', csv], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = `预约记录-${localDate()}.csv`
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>{{ user?.role === 'ADMIN' ? '预约记录' : '我的预约' }}</h1>
    </div>
    <RouterLink v-if="user?.role === 'STUDENT'" to="/venues" class="button primary"
      >新建预约<ArrowUpRight :size="17"
    /></RouterLink>
    <button
      v-else-if="user?.role === 'ADMIN'"
      type="button"
      class="button secondary"
      :disabled="loading || !!error || !filtered.length"
      @click="exportBookings"
    >
      <Download :size="17" aria-hidden="true" />导出筛选结果
    </button>
  </div>
  <section class="panel bookings-panel">
    <div v-if="linkedBooking" class="booking-link-banner">
      <span>消息关联预约 #{{ linkedBooking }}</span>
      <RouterLink to="/bookings" class="text-link">查看全部预约</RouterLink>
    </div>
    <div class="bookings-toolbar">
      <div class="search-field">
        <Search :size="17" /><input
          :disabled="linkedBooking !== null"
          v-model="query"
          aria-label="搜索预约"
          placeholder="搜索场馆、用途或预约人…"
        />
      </div>
      <span class="muted">共 {{ filtered.length }} 条记录</span>
    </div>
    <div v-if="linkedBooking === null" class="booking-tabs">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        :class="{ active: status === tab.value }"
        @click="status = tab.value"
      >
        {{ tab.label
        }}<span>{{
          tab.value === 'ALL'
            ? bookings.length
            : bookings.filter((b) => b.status === (tab.value as BookingStatus)).length
        }}</span>
      </button>
    </div>
    <div v-if="error" class="error-state" role="alert">
      {{ error }}<button class="button secondary" @click="load">重新加载</button>
    </div>
    <div v-else-if="loading" class="loading-state">正在加载预约…</div>
    <template v-else>
      <p v-if="refreshError" class="form-error" role="status">刷新预约失败。{{ refreshError }}</p>
      <BookingTable :bookings="filtered" @updated="updated" @refresh="refresh">
        <template #extra-action="{ booking, busy }">
          <button type="button" class="subtle" :disabled="busy" @click="historySelection = booking">流程</button>
          <button v-if="user?.role === 'STUDENT'" type="button" :disabled="busy || openingBooking !== null" @click="repeatBooking(booking)">
            <RotateCcw :size="14" aria-hidden="true" />
            {{ openingBooking === booking.id ? '正在查询…' : '再次预约' }}
          </button>
        </template>
      </BookingTable>
    </template>
  </section>
  <p class="page-note">预约以审核结果为准；可在时段开始前取消。签到开放时间为开始前 15 分钟至时段结束前。</p>
  <BookingHistory v-if="historySelection" :booking="historySelection" @close="historySelection = undefined" />
  <BookingModal
    v-if="repeatSelection"
    :venue="repeatSelection.venue"
    :previous-booking="repeatSelection.booking"
    @booked="refresh"
    @close="repeatSelection = null"
  />
</template>
