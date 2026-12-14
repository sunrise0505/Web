/** 图表配色。绿色为主色，暖色只用于提醒类状态，保证与全站色板一致。 */
export const seriesColors = [
  '#16724e',
  '#4a9d7c',
  '#86bfa5',
  '#c7851a',
  '#b3546a',
  '#5b7fa6',
  '#8f7bb5',
  '#9aa69c',
]

/** 预约状态配色：正向用绿，提醒用琥珀，异常用玫红，中性用灰。 */
export const bookingStatusColors: Record<string, string> = {
  CHECKED_IN: '#16724e',
  APPROVED: '#4a9d7c',
  PENDING: '#c7851a',
  NO_SHOW: '#b3546a',
  EXPIRED: '#9aa69c',
  REJECTED: '#8f7bb5',
  CANCELLED: '#c7cdc4',
}

export const repairStatusColors: Record<string, string> = {
  SUBMITTED: '#c7851a',
  PROCESSING: '#5b7fa6',
  RESOLVED: '#16724e',
  CANCELLED: '#c7cdc4',
}

export const loanStatusColors: Record<string, string> = {
  PENDING: '#c7851a',
  APPROVED: '#5b7fa6',
  REJECTED: '#b3546a',
  ISSUED: '#4a9d7c',
  RETURN_REQUESTED: '#b96a34',
  RETURNED: '#16724e',
  CANCELLED: '#c7cdc4',
}

export const colorAt = (index: number) => seriesColors[index % seriesColors.length]
