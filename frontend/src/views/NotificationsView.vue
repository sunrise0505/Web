<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Bell, CheckCheck, RefreshCw, ArrowUpRight } from 'lucide-vue-next'
import { request } from '../api'
import { notify } from '../state'
import { displayTime, setUnreadCount, refreshUnreadCount, unreadCount } from '../community'
import type { Notification, PageResult } from '../community'
import ResultPagination from '../components/ResultPagination.vue'

const router = useRouter()
const page = ref(0), unreadOnly = ref(false), loading = ref(true), error = ref('')
const busy = ref<number | 'all' | null>(null)
const result = ref<PageResult<Notification>>({ items: [], totalElements: 0, totalPages: 0, page: 0 })
let version = 0
onUnmounted(() => { version++ })
async function load() {
  const current = ++version
  loading.value = true
  error.value = ''
  try {
    const data = await request<PageResult<Notification> & { unreadCount: number }>(`/api/notifications?page=${page.value}&unreadOnly=${unreadOnly.value}`)
    if (current !== version) return
    if (page.value > 0 && !data.items.length) { page.value = Math.max(0, data.totalPages - 1); return }
    result.value = data
    setUnreadCount(data.unreadCount)
  } catch (e) {
    if (current === version) error.value = (e as Error).message
  } finally {
    if (current === version) loading.value = false
  }
}
watch(page, load, { immediate: true })
watch(unreadOnly, () => { if (page.value) page.value = 0; else void load() })
async function read(item: Notification, navigate = false) {
  if (busy.value !== null) return
  busy.value = item.id
  try {
    if (!item.readAt) await request(`/api/notifications/${item.id}/read`, { method: 'POST' })
    void refreshUnreadCount()
    if (navigate) {
      if (item.reviewId) await router.push({ path: '/reviews', query: { reviewId: item.reviewId } })
      else if (item.bookingId) await router.push({ path: '/bookings', query: { bookingId: item.bookingId } })
    } else await load()
  } catch (e) {
    notify((e as Error).message, true)
  } finally { busy.value = null }
}
async function readAll() {
  if (busy.value !== null) return
  busy.value = 'all'
  try {
    await request('/api/notifications/read-all', { method: 'POST' })
    await load()
    notify('消息已全部标为已读')
  } catch (e) { notify((e as Error).message, true) }
  finally { busy.value = null }
}
</script>

<template>
  <div class="page-heading community-heading">
    <div><span class="community-eyebrow">预约动态 · 服务提醒</span><h1>消息中心</h1></div>
    <div class="community-actions">
      <button class="button secondary" :disabled="loading || busy !== null" @click="load"><RefreshCw :size="16" aria-hidden="true" />刷新</button>
      <button class="button primary" :disabled="loading || busy !== null || unreadCount === 0" @click="readAll"><CheckCheck :size="17" aria-hidden="true" />{{ busy === 'all' ? '正在处理…' : '全部已读' }}</button>
    </div>
  </div>
  <div class="community-intro"><Bell :size="23" aria-hidden="true" /><p>审核结果、签到提醒和评价回复都在这里。<span>消息随账号保存，点击即可查看相关记录。</span></p><strong>{{ unreadCount }} <small>条未读</small></strong></div>
  <section class="community-panel" aria-label="消息列表">
    <div class="community-toolbar">
      <div class="community-tabs" aria-label="消息筛选">
        <button :class="{ active: !unreadOnly }" :aria-pressed="!unreadOnly" :disabled="busy !== null" @click="unreadOnly = false">全部消息</button>
        <button :class="{ active: unreadOnly }" :aria-pressed="unreadOnly" :disabled="busy !== null" @click="unreadOnly = true">未读消息</button>
      </div>
      <span class="muted">共 {{ result.totalElements }} 条</span>
    </div>
    <div v-if="error" class="error-state" role="alert">{{ error }}<button class="button secondary" @click="load">重新加载</button></div>
    <div v-else-if="loading" class="loading-state" role="status">正在加载消息…</div>
    <div v-else-if="!result.items.length" class="empty-state"><Bell :size="30" aria-hidden="true" /><strong>{{ unreadOnly ? '没有未读消息' : '暂时没有消息' }}</strong><span class="muted">有新的预约动态时，会显示在这里。</span></div>
    <ul v-else class="notification-list">
      <li v-for="item in result.items" :key="item.id" :class="{ 'is-unread': !item.readAt }">
        <span class="notification-dot" :title="item.readAt ? '已读' : '未读'"></span>
        <div class="notification-content">
          <div class="notification-title"><h2>{{ item.title }}</h2><span v-if="!item.readAt" class="community-tag">未读</span></div>
          <p>{{ item.message }}</p><time>{{ displayTime(item.createdAt) }}</time>
        </div>
        <div class="notification-actions">
          <button v-if="item.bookingId || item.reviewId" class="text-link" :disabled="busy !== null" @click="read(item, true)">{{ item.reviewId ? '查看评价' : '查看预约' }}<ArrowUpRight :size="15" aria-hidden="true" /></button>
          <button v-if="!item.readAt" class="notification-read" :disabled="busy !== null" @click="read(item)">标为已读</button>
        </div>
      </li>
    </ul>
    <ResultPagination :page="page" :total-pages="result.totalPages" :total-elements="result.totalElements" :busy="loading || busy !== null" @change="page = $event" />
  </section>
  <p class="page-note">签到提醒在预约开始前 15 分钟起生成；最终可操作状态以预约记录为准。</p>
</template>
