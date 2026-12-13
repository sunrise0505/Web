<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { HandHeart, Plus } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { serviceTimestamp } from '../campus-services'
import { venueLocation } from '../types'
import type { Venue } from '../types'

const statuses = { ENROLLED: '已报名', CANCELLED: '已取消', COMPLETED: '已完成', ABSENT: '未到岗' }
type Status = keyof typeof statuses
interface Shift {
  id: number; startsAt: string; endsAt: string; capacity: number; enrolled: number
  myStatus: Status | null; myMinutes: number; canEnroll: boolean; canCancel: boolean; canConfirm: boolean; plannedMinutes: number
}
interface Position { id: number; title: string; description: string; venueName: string; campus: string; shifts: Shift[] }
interface Roster { id: number; studentName: string; status: Status; serviceMinutes: number; confirmedBy: string | null }
interface Portal { positions: Position[]; totalMinutes: number }

const studentPath = '/api/volunteering'
const adminPath = '/api/admin/volunteering'
const admin = computed(() => user.value?.role === 'ADMIN')
const data = ref<Portal>({ positions: [], totalMinutes: 0 }), venues = ref<Venue[]>([])
const loading = ref(true), busy = ref(false), error = ref(''), rosterError = ref('')
const formOpen = ref(false), shiftFor = ref<number>(), rosterFor = ref<number>()
const rosterLoading = ref(false)
const roster = ref<Roster[]>([]), minutes = reactive<Record<number, number | ''>>({})
const positionForm = reactive({ title: '', description: '', venueId: 0 })
const shiftForm = reactive({ startsAt: '', endsAt: '', capacity: 5 })
const campus = ref(''), onlyMine = ref(false)
const campusNames = computed(() => [...new Set(data.value.positions.map(position => position.campus))])
const filtered = computed(() => data.value.positions.filter(p => !campus.value || p.campus === campus.value)
  .map(p => ({ ...p, shifts: onlyMine.value ? p.shifts.filter(s => s.myStatus) : p.shifts }))
  .filter(p => !onlyMine.value || p.shifts.length))

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [portal, directory] = await Promise.all([request<Portal>(studentPath), admin.value ? request<Venue[]>('/api/venues') : Promise.resolve([])])
    data.value = portal
    venues.value = directory
  } catch (e) { error.value = (e as Error).message }
  finally { loading.value = false }
}
let rosterVersion = 0
async function viewRoster(id: number) {
  const version = ++rosterVersion
  rosterLoading.value = true
  rosterFor.value = id
  roster.value = []
  rosterError.value = ''
  try {
    const [result, portal] = await Promise.all([
      request<Roster[]>(`${adminPath}/shifts/${id}/roster`),
      request<Portal>(studentPath),
    ])
    if (rosterFor.value === id && version === rosterVersion) {
      roster.value = result
      data.value = portal
    }
  } catch (e) {
    if (rosterFor.value === id && version === rosterVersion) rosterError.value = (e as Error).message
  } finally {
    if (version === rosterVersion) rosterLoading.value = false
  }
}
async function save(path: string, message: string, body?: object, method = 'POST') {
  if (busy.value) return false
  busy.value = true
  try {
    await request(path, { method, body: body ? JSON.stringify(body) : undefined })
    notify(message)
    await load()
    if (rosterFor.value !== undefined) await viewRoster(rosterFor.value)
    return true
  } catch (e) { notify((e as Error).message, true); return false }
  finally { busy.value = false }
}
async function addPosition() {
  if (await save(`${adminPath}/positions`, '岗位已发布', positionForm)) {
    formOpen.value = false
    Object.assign(positionForm, { title: '', description: '', venueId: 0 })
  }
}
async function addShift(id: number) {
  if (await save(`${adminPath}/positions/${id}/shifts`, '班次已添加', shiftForm)) shiftFor.value = undefined
}
function openShift(id: number) {
  shiftFor.value = shiftFor.value === id ? undefined : id
  Object.assign(shiftForm, { startsAt: '', endsAt: '', capacity: 5 })
}
function attendance(shift: Shift, entry: Roster) {
  const value = minutes[entry.id]
  if (typeof value !== 'number' || !Number.isInteger(value) || value < 0 || value > shift.plannedMinutes) return
  return save(`${adminPath}/shifts/${shift.id}/roster/${entry.id}`, '到岗记录已确认', { minutes: value })
}
onMounted(load)
</script>

<template>
  <div class="page-heading">
    <div><h1>体育志愿服务</h1><p v-if="!admin" class="muted">累计服务 {{ data.totalMinutes }} 分钟</p></div>
    <button v-if="admin" class="button primary" @click="formOpen = !formOpen"><Plus :size="17" />{{ formOpen ? '关闭表单' : '发布志愿岗位' }}</button>
  </div>
  <form v-if="admin && formOpen" class="panel service-form" @submit.prevent="addPosition">
    <h2>发布志愿岗位</h2>
    <label class="form-field">岗位名称<input v-model.trim="positionForm.title" required maxlength="80" placeholder="例如 比赛检录" /></label>
    <label class="form-field">服务场馆<select v-model="positionForm.venueId" required>
      <option :value="0" disabled>请选择场馆</option>
      <option v-for="venue in venues" :key="venue.id" :value="venue.id">{{ venueLocation(venue) }} · {{ venue.name }}</option>
    </select></label>
    <label class="form-field">职责说明<textarea v-model.trim="positionForm.description" required maxlength="600" rows="3" /></label>
    <button class="button primary" :disabled="busy || !positionForm.venueId">发布岗位</button>
  </form>
  <div class="service-filters">
    <label class="form-field">校区<select v-model="campus"><option value="">全部校区</option><option v-for="name in campusNames" :key="name">{{ name }}</option></select></label>
    <label v-if="!admin"><input v-model="onlyMine" type="checkbox" /> 仅看我的报名</label>
  </div>
  <p v-if="loading" role="status">正在读取志愿岗位…</p>
  <div v-else-if="error" class="error-state" role="alert">{{ error }}<button class="button secondary" @click="load">重试</button></div>
  <div v-else-if="!filtered.length" class="panel empty-state"><HandHeart :size="28" /><strong>暂无匹配的志愿岗位</strong></div>
  <div v-else class="service-list">
    <article v-for="position in filtered" :key="position.id" class="panel service-card">
      <header class="service-card-heading">
        <div><h2>{{ position.title }}</h2><p>{{ position.campus }} · {{ position.venueName }}</p></div>
        <button v-if="admin" type="button" class="button secondary" :disabled="busy" @click="openShift(position.id)">{{ shiftFor === position.id ? '收起' : '添加班次' }}</button>
      </header>
      <p class="service-body">{{ position.description }}</p>
      <form v-if="admin && shiftFor === position.id" class="service-inline-form" @submit.prevent="addShift(position.id)">
        <div class="service-form-grid">
          <label class="form-field">开始时间<input v-model="shiftForm.startsAt" type="datetime-local" required /></label>
          <label class="form-field">结束时间<input v-model="shiftForm.endsAt" type="datetime-local" required /></label>
        </div>
        <label class="form-field">招募人数<input v-model.number="shiftForm.capacity" type="number" min="1" max="200" required /></label>
        <button class="button primary" :disabled="busy">确认班次</button>
      </form>
      <p v-if="!position.shifts.length" class="muted">暂无班次</p>
      <ul v-else class="service-list service-entry-list">
        <li v-for="shift in position.shifts" :key="shift.id" class="service-note">
          <header class="service-card-heading">
            <strong>{{ serviceTimestamp(shift.startsAt) }} 至 {{ serviceTimestamp(shift.endsAt) }}</strong>
            <span v-if="shift.myStatus" class="service-tag" :data-state="shift.myStatus">{{ statuses[shift.myStatus] }}</span>
          </header>
          <p>报名 {{ shift.enrolled }} / {{ shift.capacity }} 人<span v-if="shift.myStatus === 'COMPLETED'"> · 已确认 {{ shift.myMinutes }} 分钟</span></p>
          <div class="service-actions">
            <button v-if="shift.canEnroll" class="button primary" :disabled="busy" @click="save(`${studentPath}/shifts/${shift.id}/signup`, '报名成功')">报名班次</button>
            <button v-if="shift.canCancel" class="button secondary" :disabled="busy" @click="save(`${studentPath}/shifts/${shift.id}/signup`, '报名已取消', undefined, 'DELETE')">取消报名</button>
            <button v-if="admin" class="button secondary" :disabled="busy" @click="rosterFor === shift.id ? rosterFor = undefined : viewRoster(shift.id)">{{ rosterFor === shift.id ? '收起名单' : '查看报名名单' }}</button>
          </div>
          <div v-if="admin && rosterFor === shift.id" class="service-inline-form">
            <p v-if="rosterLoading" role="status">正在读取报名名单…</p>
            <p v-else-if="rosterError" class="form-error" role="alert">{{ rosterError }}</p>
            <p v-else-if="!roster.length">暂无报名</p>
            <ul v-else class="service-list service-entry-list">
              <li v-for="entry in roster" :key="entry.id" class="panel service-roster-entry">
                <strong>{{ entry.studentName }} · {{ statuses[entry.status] }}</strong>
                <p v-if="entry.confirmedBy">{{ entry.serviceMinutes }} 分钟 · {{ entry.confirmedBy }}确认</p>
                <form v-if="shift.canConfirm && entry.status === 'ENROLLED'" class="service-actions" @submit.prevent="attendance(shift, entry)">
                  <label class="form-field">实际服务分钟数（未到岗填 0）
                    <input v-model.number="minutes[entry.id]" type="number" required min="0" :max="shift.plannedMinutes" />
                  </label>
                  <button class="button primary" :disabled="busy">确认到岗</button>
                </form>
              </li>
            </ul>
          </div>
        </li>
      </ul>
    </article>
  </div>
</template>
