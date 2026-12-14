import { ref, watch } from 'vue'
import { request } from './api'
import { user } from './state'

export interface PageResult<T> {
  items: T[]
  totalElements: number
  totalPages: number
  page: number
}
export interface Notification {
  id: number
  type: string
  title: string
  message: string
  bookingId: number | null
  reviewId: number | null
  loanId: number | null
  lostItemId: number | null
  volunteerShiftId: number | null
  createdAt: string
  readAt: string | null
}
export interface Review {
  id: number
  bookingId: number | null
  venueId: number
  venueName: string
  authorName: string
  rating: number
  comment: string
  createdAt: string
  reply: string | null
  repliedAt: string | null
}

export const unreadCount = ref(0)
export const latestLostId = ref(0)
export const seenLostId = ref(0)
function seenKey(id: number) { return `lost-found:seen:${id}` }
export function markLostSeen(id: number) {
  const account = user.value?.id
  if (!account || id <= seenLostId.value) return
  seenLostId.value = id
  try { localStorage.setItem(seenKey(account), String(id)) } catch { /* 当前标签页仍可使用 */ }
}
export const notificationCountError = ref(false)
let countVersion = 0
watch(() => user.value?.id, id => {
  latestLostId.value = 0
  seenLostId.value = 0
  if (id) {
    try { seenLostId.value = positiveId(localStorage.getItem(seenKey(id))) ?? 0 } catch { /* 存储不可用 */ }
  }
  countVersion++
  unreadCount.value = 0
  notificationCountError.value = false
}, { flush: 'sync', immediate: true })

export function setUnreadCount(count: number) {
  countVersion++
  unreadCount.value = count
  notificationCountError.value = false
}

export async function refreshUnreadCount() {
  const accountId = user.value?.id
  if (accountId === undefined) return
  const version = ++countVersion
  try {
    const result = await request<{ count: number; latestLostId: number }>('/api/notifications/unread-count')
    if (version === countVersion && accountId === user.value?.id) {
      unreadCount.value = result.count
      latestLostId.value = result.latestLostId ?? 0
      notificationCountError.value = false
    }
  } catch {
    if (version === countVersion && accountId === user.value?.id) notificationCountError.value = true
  }
}

export const displayTime = (value: string) => value.replace('T', ' ').slice(0, 16)
export function positiveId(value: unknown): number | null {
  if (typeof value !== 'string' || !/^\d+$/.test(value)) return null
  const id = Number(value)
  return Number.isSafeInteger(id) && id > 0 ? id : null
}
