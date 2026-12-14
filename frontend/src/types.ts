export interface User {
  id: number
  username: string
  displayName: string
  role: 'ADMIN' | 'STUDENT'
  hasAvatar: boolean
}
export interface Venue {
  id: number
  name: string
  category: string
  campus: string
  campusId?: number | null
  location: string
  description: string
  capacity: number
  openHour: number
  closeHour: number
  enabled: boolean
  deleted?: boolean
  theme: 'court' | 'pool' | 'studio' | 'field'
}
export type BookingStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'CHECKED_IN' | 'EXPIRED' | 'NO_SHOW'
export type BookingAction = 'approve' | 'reject' | 'cancel' | 'check-in'
export interface Booking {
  id: number
  venueId: number
  venueName: string
  courtId?: number | null
  courtName?: string
  venueCategory?: string
  location: string
  userName: string
  date: string
  startHour: number
  durationHours: number
  participants: number
  purpose: string
  status: BookingStatus
  createdAt: string
  availableActions: BookingAction[]
}
export interface NamedCount {
  name: string
  count: number
  share: number
}
export interface Statistics {
  startDate: string
  endDate: string
  daily: { date: string; count: number }[]
  campuses: { name: string; venueCount: number; openCount: number; bookingCount: number }[]
  statuses: { status: BookingStatus; count: number; share: number }[]
  rates: {
    total: number
    approvalRate: number
    cancelRate: number
    noShowRate: number
    expireRate: number
    checkInRate: number
  }
  categories: NamedCount[]
  venueRanking: {
    venueId: number
    name: string
    campus: string
    category: string
    count: number
    ratio: number
  }[]
  repairs: { total: number; open: number; byStatus: Record<string, number>; categories: NamedCount[] }
  loans: {
    total: number
    byStatus: Record<string, number>
    items: number
    stock: number
    available: number
    utilizationRate: number
  }
  activities: { published: number; total: number; capacity: number; enrollments: number; fillRate: number }
  reviews: {
    total: number
    averageRating: number
    replied: number
    replyRate: number
    positiveRate: number
    venueRatings: { venueId: number; name: string; campus: string; averageRating: number; count: number }[]
  }
}
export interface MonitorHour {
  hour: number
  label: string
  requests: number
  errors: number
  slow: number
  avgMs: number
}
export interface Monitor {
  generatedAt: string
  system: {
    uptimeSeconds: number
    startedAtMillis: number
    javaVersion: string
    threads: number
    heapUsedMb: number
    heapMaxMb: number
    heapPercent: number
    nonHeapUsedMb: number
    profile: string
    dbHealthy: boolean
    dbPingMs: number
    dbError: string | null
    poolName?: string
    poolMax?: number
    poolActive: number
    poolIdle: number
    poolTotal: number
    poolWaiting: number
  }
  traffic: {
    onlineUsers: number
    activeSessions: number
    requests24h: number
    errors24h: number
    slow24h: number
    avgMs24h: number
    errorRate24h: number
    totalRequests: number
    totalErrors: number
    totalSlow: number
    avgMsTotal: number
    errorRateTotal: number
    hourly: MonitorHour[]
  }
  today: {
    bookings: number
    checkedIn: number
    noShow: number
    checkInRate: number
    occupiedSlots: number
    openSlots: number
    occupancyRate: number
    pendingBookings: number
    openRepairs: number
    processingRepairs: number
    pendingLoans: number
    approvedLoans: number
    overdueLoans: number
    pendingPasswordResets: number
    users: number
  }
}
export interface Court {
  id: number
  name: string
  deleted: boolean
  enabled: boolean
}
export interface BookingEvent {
  id: number
  actorName: string
  action: BookingAction | 'create'
  fromStatus: BookingStatus | null
  toStatus: BookingStatus
  createdAt: string
}
export interface Slot {
  hour: number
  status: 'AVAILABLE' | 'BUSY' | 'EXPIRED' | 'CLOSED'
}
export interface Dashboard {
  venueCount: number
  openVenues: number
  todayBookings: number
  pendingBookings: number
  totalBookings: number
  trend: { date: string; count: number }[]
  recentBookings: Booking[]
}
export const statusLabels: Record<BookingStatus, string> = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '未通过',
  CANCELLED: '已取消',
  CHECKED_IN: '已签到',
  EXPIRED: '已过期',
  NO_SHOW: '未签到',
}
export const hourText = (hour: number) => `${String(hour).padStart(2, '0')}:00`
export function localDate(date = new Date()) {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(date)
}
export const categories = ['羽毛球', '篮球', '游泳', '健身', '足球', '网球']
export const bookingPurposes = ['日常锻炼', '专项训练', '班级活动', '社团活动', '比赛活动', '课程教学']

export const campuses = [
  '中心校区',
  '洪家楼校区',
  '趵突泉校区',
  '千佛山校区',
  '兴隆山校区',
  '软件园校区',
  '威海校区',
  '青岛校区',
]
export const venueLocation = (v: Venue) =>
  v.location.startsWith(v.campus) ? v.location : `${v.campus} · ${v.location}`
