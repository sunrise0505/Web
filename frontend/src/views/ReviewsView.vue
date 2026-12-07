<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowLeft, Star } from 'lucide-vue-next'
import { request } from '../api'
import { user, notify } from '../state'
import { displayTime, positiveId } from '../community'
import type { PageResult, Review } from '../community'
import { hourText } from '../types'
import type { Booking, Venue } from '../types'
import ResultPagination from '../components/ResultPagination.vue'

const route = useRoute()
const venueId = computed(() => positiveId(route.params.venueId))
const reviewId = computed(() => positiveId(route.query.reviewId))
const admin = computed(() => user.value?.role === 'ADMIN')
const mode = ref<'eligible' | 'mine'>('eligible')
const onlyPending = ref(false)
const page = ref(0)
const loading = ref(true)
const error = ref('')
const saving = ref(false)
const result = ref<PageResult<Review> & { averageRating?: number | null }>()
const bookings = ref<Booking[]>([])
const venueName = ref('')
const editor = ref<number | null>(null)
const rating = ref(0)
const content = ref('')
const formError = ref('')
const eligible = computed(() => !venueId.value && !admin.value && !reviewId.value && mode.value === 'eligible')
const management = computed(() => admin.value && !venueId.value)
let version = 0
onUnmounted(() => { version++ })

async function load() {
  const current = ++version
  loading.value = true
  error.value = ''
  try {
    if (eligible.value) {
      const data = await request<Booking[]>('/api/reviews/eligible-bookings')
      if (version === current) bookings.value = data
    } else if (reviewId.value) {
      const review = await request<Review>(`/api/reviews/${reviewId.value}`)
      if (version === current) result.value = { items: [review], page: 0, totalPages: 1, totalElements: 1 }
    } else if (venueId.value) {
      const [detail, venues] = await Promise.all([
        request<PageResult<Review> & { averageRating: number }>(`/api/venues/${venueId.value}/reviews?page=${page.value}`),
        request<Venue[]>('/api/venues'),
      ])
      if (version === current) {
        venueName.value = venues.find(v => v.id === venueId.value)?.name ?? '场馆'
        result.value = detail
      }
    } else {
      const path = admin.value ? `/api/admin/reviews?unrepliedOnly=${onlyPending.value}&` : '/api/reviews/mine?'
      const data = await request<PageResult<Review>>(`${path}page=${page.value}`)
      if (version === current) {
        if (page.value > 0 && !data.items.length) page.value = Math.max(0, data.totalPages - 1)
        else result.value = data
      }
    }
  } catch (e) {
    if (version === current) error.value = (e as Error).message
  } finally {
    if (version === current) loading.value = false
  }
}

function start(id: number | null) {
  editor.value = id
  rating.value = 0
  content.value = ''
  formError.value = ''
}

watch([venueId, reviewId, mode, onlyPending], () => {
  start(null)
  if (page.value) page.value = 0
  else void load()
}, { immediate: true })
watch(page, () => { start(null); void load() })

async function submit(id: number, isReply: boolean) {
  if (saving.value) return
  const message = content.value.trim()
  if (!message || message.length > 1000 || (!isReply && (rating.value < 1 || rating.value > 5))) {
    formError.value = isReply ? '请填写 1～1000 字的回复。' : '请选择评分并填写 1～1000 字的评价。'
    return
  }
  const requestVersion = version
  saving.value = true
  formError.value = ''
  try {
    await request<Review>(isReply ? `/api/admin/reviews/${id}/reply` : `/api/bookings/${id}/review`, {
      method: isReply ? 'PUT' : 'POST',
      body: JSON.stringify(isReply ? { reply: message } : { rating: rating.value, comment: message }),
    })
    if (version !== requestVersion) return
    notify(isReply ? '回复已发送' : '评价已提交')
    start(null)
    if (isReply || mode.value === 'mine') await load()
    else mode.value = 'mine'
  } catch (e) {
    if (version === requestVersion) formError.value = (e as Error).message
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="page-heading community-heading">
    <div>
      <h1>{{ venueId ? '场馆评价' : reviewId ? '评价详情' : admin ? '评价管理' : '我的评价' }}</h1>
      <p v-if="venueId && venueName" class="muted">{{ venueName }}</p>
    </div>
    <RouterLink v-if="venueId || reviewId" :to="venueId ? '/venues' : '/reviews'" class="button secondary">
      <ArrowLeft :size="17" aria-hidden="true" />{{ venueId ? '返回场馆' : '返回评价列表' }}
    </RouterLink>
  </div>
  <section class="community-panel" aria-label="评价列表">
    <div v-if="!venueId && !reviewId" class="community-toolbar">
      <label v-if="admin" class="review-filter"><input v-model="onlyPending" type="checkbox" :disabled="saving" />仅看待回复</label>
      <div v-else class="community-tabs" aria-label="评价筛选">
        <button :class="{ active: mode === 'eligible' }" :aria-pressed="mode === 'eligible'" :disabled="saving" @click="mode = 'eligible'">待评价</button>
        <button :class="{ active: mode === 'mine' }" :aria-pressed="mode === 'mine'" :disabled="saving" @click="mode = 'mine'">已评价</button>
      </div>
    </div>
    <div v-if="error" class="error-state" role="alert">{{ error }}<button class="button secondary" @click="load">重新加载</button></div>
    <div v-else-if="loading" class="loading-state" role="status">正在加载评价…</div>
    <template v-else-if="eligible">
      <p class="review-note">预约已签到且使用结束后可评价，每条预约限评一次。</p>
      <p v-if="bookings.length === 100" class="review-note">当前显示最近 100 条待评价预约。</p>
      <div v-if="!bookings.length" class="empty-state">暂无待评价预约</div>
      <ul v-else class="review-list">
        <li v-for="booking in bookings" :key="booking.id">
          <div class="review-heading">
            <div><h2>{{ booking.venueName }}</h2>
              <p class="muted">{{ booking.date }} · {{ hourText(booking.startHour) }}–{{ hourText(booking.startHour + booking.durationHours) }}</p>
            </div>
            <button v-if="editor !== booking.id" class="button secondary" :disabled="saving" @click="start(booking.id)">写评价</button>
          </div>
          <form v-if="editor === booking.id" class="review-form" @submit.prevent="submit(booking.id, false)">
            <fieldset :disabled="saving" class="rating-options">
              <legend>评分</legend>
              <label v-for="score in 5" :key="score" :class="{ selected: rating === score }">
                <input v-model="rating" type="radio" name="rating" :value="score" required />{{ score }} 星
              </label>
            </fieldset>
            <label>使用体验<textarea v-model="content" required maxlength="1000" rows="3" placeholder="例如场地设施、卫生或使用体验" :disabled="saving" /></label>
            <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>
            <div class="community-actions"><button class="button primary" :disabled="saving">提交评价</button><button type="button" class="button secondary" :disabled="saving" @click="start(null)">取消</button></div>
          </form>
        </li>
      </ul>
    </template>
    <template v-else-if="result">
      <div v-if="venueId && result.totalElements" class="review-summary">
        <Star :size="23" aria-hidden="true" /><strong>{{ result.averageRating?.toFixed(1) }}</strong><span> / 5 · {{ result.totalElements }} 条评价</span>
      </div>
      <div v-if="!result.items.length" class="empty-state">{{ onlyPending ? '暂无待回复评价' : '暂无评价' }}</div>
      <ul v-else class="review-list">
        <li v-for="review in result.items" :key="review.id">
          <div class="review-heading">
            <div><h2>{{ venueId ? review.authorName : review.venueName }}</h2><time class="muted">{{ displayTime(review.createdAt) }}</time></div>
            <span class="review-rating"><Star :size="16" aria-hidden="true" />{{ review.rating }} / 5</span>
          </div>
          <p class="review-text">{{ review.comment }}</p>
          <div v-if="review.reply" class="review-reply">
            <strong>管理员回复</strong><time v-if="review.repliedAt" class="muted">{{ displayTime(review.repliedAt) }}</time><p class="review-text">{{ review.reply }}</p>
          </div>
          <template v-else-if="management">
            <button v-if="editor !== review.id" class="button secondary" :disabled="saving" @click="start(review.id)">回复评价</button>
            <form v-else class="review-form" @submit.prevent="submit(review.id, true)">
              <label>管理员回复<textarea v-model="content" required maxlength="1000" rows="3" :disabled="saving" /></label>
              <p class="muted">每条评价可回复一次，提交后会通知评价人。</p>
              <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>
              <div class="community-actions"><button class="button primary" :disabled="saving">发送回复</button><button type="button" class="button secondary" :disabled="saving" @click="start(null)">取消</button></div>
            </form>
          </template>
        </li>
      </ul>
      <ResultPagination :page="page" :total-pages="result.totalPages" :total-elements="result.totalElements" :busy="saving" @change="page = $event" />
    </template>
  </section>
</template>
