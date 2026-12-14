<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { positiveId } from '../community'
import { HandHeart, Plus } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { serviceTimestamp } from '../campus-services'
import { venueLocation } from '../types'
import type { Venue } from '../types'
import VolunteerShiftFields, { newShift, shiftError } from '../components/VolunteerShiftFields.vue'

const statuses = { ENROLLED: '已报名', CANCELLED: '已取消', COMPLETED: '已完成', ABSENT: '未到岗' }
type Status = keyof typeof statuses
interface Shift {
  id: number; startsAt: string; endsAt: string; capacity: number; enrolled: number
  myStatus: Status | null; myMinutes: number; canEnroll: boolean; canCancel: boolean; canConfirm: boolean; creditMinutes: number; deleted: boolean
}
interface Position { id: number; title: string; description: string; venueName: string; campus: string; shifts: Shift[]; deleted: boolean }
interface Roster { id: number; studentName: string; status: Status; serviceMinutes: number; confirmedBy: string | null }
interface Portal { positions: Position[]; totalMinutes: number }

const studentPath = '/api/volunteering'
const adminPath = '/api/admin/volunteering'
const admin = computed(() => user.value?.role === 'ADMIN')
const route = useRoute(), router = useRouter()
const linkedShift = computed(() => admin.value ? positiveId(route.query.shiftId) : null)
const data = ref<Portal>({ positions: [], totalMinutes: 0 }), venues = ref<Venue[]>([])
const loading = ref(true), busy = ref(false), error = ref(''), rosterError = ref('')
const formOpen = ref(false), shiftFor = ref<number>(), rosterFor = ref<number>()
const rosterLoading = ref(false)
const roster = ref<Roster[]>([]), minutes = reactive<Record<number, number | ''>>({})
const positionForm = reactive({ title: '', description: '', venueId: 0 })
let nextShiftKey = 0
const newRow = () => ({ key: ++nextShiftKey, draft: newShift() })
const shiftRows = ref([newRow()])
const shiftForm = ref(newShift())
const campus = ref(''), onlyMine = ref(false), showDeleted = ref(false)
const portalPath = computed(() => admin.value
  ? `${studentPath}?includeDeleted=${showDeleted.value || !!linkedShift.value}`
  : `${studentPath}?mineOnly=${onlyMine.value}`)
const campusNames = computed(() => [...new Set(data.value.positions.map(position => position.campus))])
const filtered = computed(() => linkedShift.value
  ? data.value.positions.map(p => ({ ...p, shifts: p.shifts.filter(s => s.id === linkedShift.value) }))
      .filter(p => p.shifts.length)
  : data.value.positions.filter(p => !campus.value || p.campus === campus.value)
  .map(p => ({ ...p, shifts: onlyMine.value ? p.shifts.filter(s => s.myStatus) : p.shifts }))
  .filter(p => !onlyMine.value || p.shifts.length))

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [portal, directory] = await Promise.all([request<Portal>(portalPath.value), admin.value ? request<Venue[]>('/api/venues') : Promise.resolve([])])
    data.value = portal
    venues.value = directory
    const id = linkedShift.value
    if (id && filtered.value.length && rosterFor.value !== id) await viewRoster(id, false)
  } catch (e) { error.value = (e as Error).message }
  finally { loading.value = false }
}
let rosterVersion = 0
async function viewRoster(id: number, refreshPortal = true) {
  const version = ++rosterVersion
  rosterLoading.value = true
  rosterFor.value = id
  roster.value = []
  rosterError.value = ''
  try {
    const [result, portal] = await Promise.all([
      request<Roster[]>(`${adminPath}/shifts/${id}/roster`),
      refreshPortal ? request<Portal>(portalPath.value) : Promise.resolve(data.value),
    ])
    if (rosterFor.value === id && version === rosterVersion) {
      roster.value = result
      data.value = portal
      const shift = portal.positions.flatMap(p => p.shifts).find(s => s.id === id)
      if (shift?.canConfirm) {
        for (const entry of result) {
          if (entry.status === 'ENROLLED') minutes[entry.id] ??= shift.creditMinutes
        }
      }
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
async function changeVisibility(position: Position, shift?: Shift) {
  const target = shift ?? position
  const kind = shift ? '班次' : '岗位'
  const name = shift ? `${position.title} · ${serviceTimestamp(shift.startsAt)}` : position.title
  if (!target.deleted && !window.confirm(`删除${kind}「${name}」？${shift ? '此班次' : '岗位及其班次'}将从招募列表隐藏，已有报名记录和志愿时长保留。可在“显示已删除”中恢复。`)) return
  rosterFor.value = undefined
  shiftFor.value = undefined
  const path = `${adminPath}/${shift ? 'shifts' : 'positions'}/${target.id}`
  if (target.deleted) await save(path + '/restore', kind + '已恢复')
  else await save(path, kind + '已删除', undefined, 'DELETE')
}

async function addPosition() {
  const shifts = shiftRows.value.map(row => row.draft)
  const windows = new Set<string>()
  for (const [index, shift] of shifts.entries()) {
    const issue = shiftError(shift)
    if (issue) return notify(`班次 ${index + 1}：${issue}`, true)
    const key = `${shift.startsAt}/${shift.endsAt}`
    if (windows.has(key)) return notify(`班次 ${index + 1} 与前面的班次时间完全相同`, true)
    windows.add(key)
  }
  if (await save(`${adminPath}/positions`, `已发布岗位及 ${shifts.length} 个班次`, { ...positionForm, shifts })) {
    formOpen.value = false
    shiftRows.value = [newRow()]
    campus.value = ''
    Object.assign(positionForm, { title: '', description: '', venueId: 0 })
  }
}
async function addShift(id: number) {
  const issue = shiftError(shiftForm.value)
  if (issue) return notify(issue, true)
  if (await save(`${adminPath}/positions/${id}/shifts`, '班次已添加', shiftForm.value)) shiftFor.value = undefined
}
function openShift(id: number) {
  shiftFor.value = shiftFor.value === id ? undefined : id
  shiftForm.value = newShift()
}
function attendance(shift: Shift, entry: Roster) {
  const value = minutes[entry.id]
  if (typeof value !== 'number' || !Number.isInteger(value) || value < 0 || value > shift.creditMinutes) return
  return save(`${adminPath}/shifts/${shift.id}/roster/${entry.id}`, '到岗记录已确认', { minutes: value })
}
watch(linkedShift, () => {
  rosterFor.value = undefined
  shiftFor.value = undefined
  formOpen.value = false
  void load()
}, { immediate: true })
</script>

<template>
  <div class="page-heading">
    <div><h1>体育志愿服务</h1><p v-if="!admin" class="muted">累计服务 {{ data.totalMinutes }} 分钟</p></div>
    <button v-if="linkedShift" class="button secondary" :disabled="busy" @click="router.replace('/volunteering')">查看全部岗位</button>
    <button v-else-if="admin" class="button primary" @click="formOpen = !formOpen"><Plus :size="17" />{{ formOpen ? '关闭表单' : '发布志愿岗位' }}</button>
  </div>
  <form v-if="admin && formOpen" class="panel service-form" @submit.prevent="addPosition">
    <h2>发布志愿岗位</h2>
    <label class="form-field">岗位名称<input v-model.trim="positionForm.title" required maxlength="80" placeholder="例如 比赛检录" /></label>
    <label class="form-field">服务场馆<select v-model="positionForm.venueId" required>
      <option :value="0" disabled>请选择场馆</option>
      <option v-for="venue in venues" :key="venue.id" :value="venue.id">{{ venueLocation(venue) }} · {{ venue.name }}</option>
    </select></label>
    <label class="form-field">职责说明<textarea v-model.trim="positionForm.description" required maxlength="600" rows="3" /></label>
    <fieldset v-for="(row, index) in shiftRows" :key="row.key" class="shift-row" :disabled="busy">
      <legend>班次 {{ index + 1 }}</legend>
      <button v-if="shiftRows.length > 1" type="button" class="text-link shift-remove"
        :aria-label="`移除班次 ${index + 1}`" @click="shiftRows.splice(index, 1)">移除</button>
      <VolunteerShiftFields v-model="row.draft" />
    </fieldset>
    <div class="service-actions">
      <button type="button" class="button secondary" :disabled="busy" @click="shiftRows.push(newRow())"><Plus :size="16" />添加班次</button>
      <button class="button primary" :disabled="busy || !positionForm.venueId">发布岗位</button>
    </div>
  </form>
  <div v-if="!linkedShift" class="service-filters">
    <label class="form-field">校区<select v-model="campus"><option value="">全部校区</option><option v-for="name in campusNames" :key="name">{{ name }}</option></select></label>
    <label v-if="admin"><input v-model="showDeleted" type="checkbox" :disabled="busy || loading" @change="load" /> 显示已删除</label>
    <label v-else><input v-model="onlyMine" type="checkbox" :disabled="busy || loading" @change="load" /> 仅看我的报名</label>
  </div>
  <p v-if="loading" role="status">正在读取志愿岗位…</p>
  <div v-else-if="error" class="error-state" role="alert">{{ error }}<button class="button secondary" @click="load">重试</button></div>
  <div v-else-if="!filtered.length" class="panel empty-state"><HandHeart :size="28" /><strong>{{ linkedShift ? '未找到该志愿班次' : '暂无匹配的志愿岗位' }}</strong></div>
  <div v-else class="service-list">
    <article v-for="position in filtered" :key="position.id" class="panel service-card">
      <header class="service-card-heading position-header">
        <div><h2>{{ position.title }} <span v-if="position.deleted" class="service-tag">岗位已删除</span></h2><p>{{ position.campus }} · {{ position.venueName }}</p></div>
        <div v-if="admin && !linkedShift" class="service-actions">
          <button v-if="!position.deleted" type="button" class="button secondary" :disabled="busy" @click="openShift(position.id)">{{ shiftFor === position.id ? '收起' : '添加班次' }}</button>
          <button class="button secondary" :disabled="busy" @click="changeVisibility(position)">{{ position.deleted ? '恢复岗位' : '删除岗位' }}</button>
        </div>
      </header>
      <p class="service-body">{{ position.description }}</p>
      <form v-if="admin && !position.deleted && shiftFor === position.id" class="service-inline-form" @submit.prevent="addShift(position.id)">
        <VolunteerShiftFields v-model="shiftForm" />
        <button class="button primary" :disabled="busy">确认班次</button>
      </form>
      <p v-if="!position.shifts.length" class="muted">暂无班次</p>
      <ul v-else class="service-list service-entry-list">
        <li v-for="shift in position.shifts" :key="shift.id" class="service-note">
          <header class="service-card-heading">
            <strong>{{ serviceTimestamp(shift.startsAt) }} 至 {{ serviceTimestamp(shift.endsAt) }}</strong>
            <span v-if="shift.deleted" class="service-tag">班次已删除</span>
            <span v-if="shift.myStatus" class="service-tag" :data-state="shift.myStatus">{{ statuses[shift.myStatus] }}</span>
          </header>
          <p>可获志愿时长 {{ shift.creditMinutes }} 分钟 · 报名 {{ shift.enrolled }} / {{ shift.capacity }} 人<span v-if="shift.myStatus === 'COMPLETED'"> · 已确认 {{ shift.myMinutes }} 分钟</span></p>
          <div class="service-actions">
            <button v-if="shift.canEnroll" class="button primary" :disabled="busy" @click="save(`${studentPath}/shifts/${shift.id}/signup`, '报名成功')">报名班次</button>
            <button v-if="shift.canCancel" class="button secondary" :disabled="busy" @click="save(`${studentPath}/shifts/${shift.id}/signup`, '报名已取消', undefined, 'DELETE')">取消报名</button>
            <button v-if="admin" class="button secondary" :disabled="busy" @click="rosterFor === shift.id ? rosterFor = undefined : viewRoster(shift.id)">{{ rosterFor === shift.id ? '收起名单' : '查看报名名单' }}</button>
            <button v-if="admin && !linkedShift && !position.deleted" class="button secondary" :disabled="busy" @click="changeVisibility(position, shift)">{{ shift.deleted ? '恢复班次' : '删除班次' }}</button>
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
                  <label class="form-field">确认志愿时长（最多 {{ shift.creditMinutes }} 分钟，未到岗填 0）
                    <input v-model.number="minutes[entry.id]" type="number" required min="0" :max="shift.creditMinutes" />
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

<style scoped>
.position-header { flex-wrap: wrap; }
.position-header .service-actions { margin-top: 0; }
.shift-row {
  position: relative;
  min-width: 0;
  margin: 0 0 18px;
  padding: 18px 16px 16px;
  border: 1px solid var(--line);
  border-radius: 8px;
}
.shift-row legend { padding: 0 5px; font-size: 14px; font-weight: 650; }
.shift-remove { position: absolute; right: 12px; top: -12px; padding: 0 5px; border: 0; background: transparent; }
.service-inline-form > .button { margin-top: 14px; }
</style>
