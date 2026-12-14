import type { Booking, Slot } from './types'

export const numberedSport = (category: string) => category === '羽毛球' || category === '篮球'

export function courtLabel(name: string, category: string) {
  if (!numberedSport(category)) return name
  if (name === '默认场地') return '1 号场'
  return name.replace(/^(\d+)\s*号场地?$/, '$1 号场')
}

export function bookingCourtLabel(booking: Booking) {
  // 兼容仍未返回运动类别的旧版服务。
  const category = booking.venueCategory ?? booking.venueName.match(/羽毛球|篮球/)?.[0] ?? ''
  const name = courtLabel(booking.courtName ?? '默认场地', category)
  return name === '默认场地' ? '' : name
}

export function bookingPlace(booking: Booking) {
  return [booking.venueName, bookingCourtLabel(booking)].filter(Boolean).join(' · ')
}

export interface CourtSchedule {
  id: number | null
  name: string
  enabled: boolean
  slots: Slot[]
}

// 先检查每一块场地的完整时段，不能把两块场地各自空闲的一小时拼成两小时。
function rangeStatus(court: CourtSchedule, start: number, duration: number): Slot['status'] {
  if (!court.enabled) return 'CLOSED'
  for (let h = start; h < start + duration; h++) {
    const status = court.slots.find(slot => slot.hour === h)?.status
    if (status !== 'AVAILABLE') return status ?? 'CLOSED'
  }
  return 'AVAILABLE'
}

export function timeOptions(courts: CourtSchedule[], duration: number, closeHour: number) {
  const hours = courts[0]?.slots ?? []
  return hours.filter(s => s.hour + duration <= closeHour).map(({ hour }) => {
    const choices = courts.map(c => ({
      id: c.id,
      name: c.name,
      status: rangeStatus(c, hour, duration),
    }))
    const free = choices.filter(c => c.status === 'AVAILABLE')
    const status: Slot['status'] = free.length ? 'AVAILABLE'
      : choices.some(c => c.status === 'EXPIRED') ? 'EXPIRED'
      : choices.some(c => c.status === 'BUSY') ? 'BUSY' : 'CLOSED'
    return { hour, choices, free, status }
  })
}
