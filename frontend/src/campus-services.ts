export type RepairStatus = 'SUBMITTED' | 'PROCESSING' | 'RESOLVED' | 'CANCELLED'

export interface RepairTicket {
  id: number
  venueName: string
  campus: string
  reporterName: string
  handlerName: string | null
  title: string
  category: string
  description: string
  result: string | null
  status: RepairStatus
  createdAt: string
  updatedAt: string
}

export type LoanStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'ISSUED' | 'RETURNED' | 'CANCELLED'

export interface EquipmentItem {
  id: number
  venueId: number
  venueName: string
  campus: string
  name: string
  description: string
  stock: number
  available: number
  deleted: boolean
  enabled: boolean
}

export interface Loan {
  id: number
  borrower: string
  venueName: string
  campus: string
  purpose: string
  dueDate: string
  status: LoanStatus
  overdue: boolean
  createdAt: string
  issuedAt: string | null
  returnedAt: string | null
  items: { id: number; name: string; quantity: number }[]
}

export type ActivityStatus = 'OPEN' | 'FULL' | 'CLOSED' | 'HIDDEN'

export interface CampusActivity {
  id: number
  venueId: number
  venueName: string
  campus: string
  organizer: string
  name: string
  description: string
  capacity: number
  enrolledCount: number
  startsAt: string
  signupDeadline: string
  published: boolean
  deleted: boolean
  status: ActivityStatus
  myEnrollment: 'NONE' | 'ENROLLED' | 'CANCELLED'
  canEnroll: boolean
  canCancel: boolean
}

export interface RosterEntry {
  id: number
  studentName: string
  active: boolean
  registeredAt: string
  cancelledAt: string | null
}

export const repairStatusLabels: Record<RepairStatus, string> = {
  SUBMITTED: '待受理',
  PROCESSING: '处理中',
  RESOLVED: '已完成',
  CANCELLED: '已撤回',
}

export const loanStatusLabels: Record<LoanStatus, string> = {
  PENDING: '待审核',
  APPROVED: '待发放',
  REJECTED: '未通过',
  ISSUED: '借用中',
  RETURNED: '已归还',
  CANCELLED: '已撤回',
}

export const activityStatusLabels: Record<ActivityStatus, string> = {
  OPEN: '报名中',
  FULL: '名额已满',
  CLOSED: '报名已截止',
  HIDDEN: '已暂停报名',
}

export const serviceTimestamp = (time: string) => time.replace('T', ' ').slice(0, 16)
