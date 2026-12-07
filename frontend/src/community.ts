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
export const notificationCountError = ref(false)
let countVersion = 0
watch(() => user.value?.id, () => {
  countVersion++
  unreadCount.value = 0
  notificationCountError.value = false
}, { flush: 'sync' })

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
    const result = await request<{ count: number }>('/api/notifications/unread-count')
    if (version === countVersion && accountId === user.value?.id) {
      unreadCount.value = result.count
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
