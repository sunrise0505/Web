<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { CalendarDays, Plus, X } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { activityStatusLabels, serviceTimestamp } from '../campus-services'
import type { CampusActivity, RosterEntry } from '../campus-services'
import type { Venue } from '../types'

const admin = computed(() => user.value?.role === 'ADMIN')
const activities = ref<CampusActivity[]>([])
const showDeleted = ref(false)
const venues = ref<Venue[]>([])
const mine = ref(false)
const keyword = ref('')
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const editOpen = ref(false)
const editing = ref<number>()
const emptyForm = { name: '', description: '', venueId: 0, capacity: 20, startsAt: '', endsAt: '', signupDeadline: '', published: true }
const form = reactive({ ...emptyForm })
const timeError = ref('')
const dialog = ref<HTMLDialogElement>()
const activeRoster = ref<CampusActivity>()
const roster = ref<RosterEntry[]>()
const rosterError = ref('')

const filtered = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return activities.value.filter(activity => (!mine.value || activity.myEnrollment !== 'NONE') &&
    [activity.name, activity.venueName, activity.campus].some(text => text.toLowerCase().includes(term)))
})

async function load() {
  activities.value = await request<CampusActivity[]>(admin.value ? `/api/admin/activities?includeDeleted=${showDeleted.value}` : '/api/activities')
}

async function reload() {
  try {
    error.value = ''
    await load()
  } catch (e) {
    error.value = (e as Error).message
  }
}

onMounted(async () => {
  try {
    const [, venueList] = await Promise.all([load(), admin.value ? request<Venue[]>('/api/venues') : Promise.resolve([])])
    venues.value = venueList
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
})

function edit(activity?: CampusActivity) {
  editing.value = activity?.id
  timeError.value = ''
  Object.assign(form, activity ? {
    name: activity.name, description: activity.description, venueId: activity.venueId,
    capacity: activity.capacity, startsAt: activity.startsAt.slice(0, 16), endsAt: activity.endsAt.slice(0, 16),
    signupDeadline: activity.signupDeadline.slice(0, 16), published: activity.published,
  } : emptyForm)
  editOpen.value = true
}

function validateTimes() {
  const previous = activities.value.find(item => item.id === editing.value)
  const now = Date.now()
  // datetime-local 不带时区，活动时间统一按北京时间解释。
  function isPast(field: 'startsAt' | 'endsAt' | 'signupDeadline') {
    return form[field] && form[field] !== previous?.[field].slice(0, 16)
      && Date.parse(form[field] + '+08:00') <= now
  }
  if (isPast('startsAt')) return '活动开始时间须晚于当前时间'
  if (form.startsAt && form.endsAt && form.endsAt <= form.startsAt) return '活动结束时间必须晚于开始时间'
  if (isPast('endsAt')) return '活动结束时间须晚于当前时间'
  if (isPast('signupDeadline')) return '报名截止时间须晚于当前时间'
  if (form.startsAt && form.signupDeadline > form.startsAt) return '报名截止时间不能晚于活动开始时间'
  return ''
}

async function save() {
  timeError.value = validateTimes()
  if (timeError.value) return
  const id = editing.value
  if (await run(() => request(id ? `/api/admin/activities/${id}` : '/api/admin/activities', {
    method: id ? 'PUT' : 'POST', body: JSON.stringify(form),
  }), '活动已保存')) editOpen.value = false
}

function enroll(activity: CampusActivity, enrolling: boolean) {
  return run(() => request(`/api/activities/${activity.id}/enroll`, { method: enrolling ? 'POST' : 'DELETE' }),
    enrolling ? '活动报名成功' : '报名已取消')
}

async function run(action: () => Promise<unknown>, message: string) {
  if (busy.value) return false
  busy.value = true
  try {
    await action()
    notify(message)
    try {
      await load()
    } catch (e) {
      error.value = (e as Error).message
    }
    return true
  } catch (e) {
    notify((e as Error).message, true)
    return false
  } finally {
    busy.value = false
  }
}

async function removeOrRestore(activity: CampusActivity) {
  if (!activity.deleted && !window.confirm(`确认删除 ${activity.name}？存在有效报名时无法删除。`)) return
  await run(() => request(`/api/admin/activities/${activity.id}${activity.deleted ? '/restore' : ''}`, { method: activity.deleted ? 'POST' : 'DELETE' }), activity.deleted ? '活动已恢复' : '活动已删除')
}
async function cancelEnrollment(row: RosterEntry) {
  if (!activeRoster.value || !window.confirm(`确认取消 ${row.studentName} 的报名？`)) return
  const activity = activeRoster.value
  if (await run(() => request(`/api/admin/activities/${activity.id}/enrollments/${row.id}`, { method: 'DELETE' }), '报名已取消')) {
    await showRoster(activity)
  }
}
async function showRoster(activity: CampusActivity) {
  activeRoster.value = activity
  roster.value = undefined
  rosterError.value = ''
  if (!dialog.value?.open) dialog.value?.showModal()
  try {
    const entries = await request<RosterEntry[]>(`/api/admin/activities/${activity.id}/enrollments`)
    if (activeRoster.value === activity) {
      roster.value = entries
      // 其他学生可能刚刚报名或取消，刷新卡片的名额与报名状态。
      await reload()
    }
  } catch (e) {
    if (activeRoster.value === activity) rosterError.value = (e as Error).message
  }
}
</script>

<template>
  <div class="page-heading">
    <h1>校内体育活动</h1>
    <button v-if="admin" class="button primary" :disabled="loading" @click="edit()"><Plus :size="17" />新建活动</button>
  </div>

  <form v-if="admin && editOpen" class="panel service-form" @submit.prevent="save">
    <h2>{{ editing ? '编辑活动' : '新建体育活动' }}</h2>
    <div class="service-form-grid">
      <label class="form-field">活动名称<input v-model.trim="form.name" required maxlength="80" /></label>
      <label class="form-field">活动场馆
        <select v-model="form.venueId" required>
          <option disabled :value="0">选择场馆</option>
          <option v-for="venue in venues" :key="venue.id" :value="venue.id">{{ venue.campus }} · {{ venue.name }}</option>
        </select>
      </label>
      <label class="form-field">开始时间<input v-model="form.startsAt" type="datetime-local" required @change="timeError = validateTimes()" /></label>
      <label class="form-field">结束时间<input v-model="form.endsAt" type="datetime-local" required @change="timeError = validateTimes()" /></label>
      <label class="form-field">报名截止时间<input v-model="form.signupDeadline" type="datetime-local" required @change="timeError = validateTimes()" /></label>
      <label class="form-field">活动名额<input v-model.number="form.capacity" type="number" min="1" max="1000" required /></label>
    </div>
    <p v-if="timeError" class="form-error" role="alert">{{ timeError }}</p>
    <label class="form-field">发布状态<select v-model="form.published"><option :value="true">发布活动</option><option :value="false">暂停报名（学生仍可见）</option></select></label>
    <label class="form-field">活动说明<textarea v-model.trim="form.description" required rows="3" maxlength="800" /></label>
    <div class="service-actions">
      <button class="button primary" type="submit" :disabled="busy || !form.venueId">保存活动</button>
      <button class="button secondary" type="button" :disabled="busy" @click="editOpen = false">取消</button>
    </div>
  </form>

  <div class="service-filters">
    <label v-if="admin"><input v-model="showDeleted" type="checkbox" @change="reload" /> 显示已删除</label>
    <label class="form-field">搜索活动<input v-model="keyword" type="search" placeholder="活动名称、场馆或校区" /></label>
    <div v-if="!admin" class="service-tabs" role="group" aria-label="活动列表范围">
      <button type="button" :aria-pressed="!mine" @click="mine = false">全部活动</button>
      <button type="button" :aria-pressed="mine" @click="mine = true">我的报名</button>
    </div>
  </div>
  <p v-if="loading" role="status">正在读取活动…</p>
  <p v-else-if="error" role="alert" class="form-error">{{ error }}</p>
  <div v-else-if="!filtered.length" class="panel empty-state"><CalendarDays :size="28" /><strong>暂无匹配的活动</strong></div>
  <div v-else class="service-list service-activity-grid">
    <article v-for="activity in filtered" :key="activity.id" class="panel service-card">
      <header class="service-card-heading">
        <div><h2>{{ activity.name }}</h2><p>{{ activity.campus }} · {{ activity.venueName }}</p></div>
        <span class="service-tag" :data-state="activity.status">{{ activity.deleted ? '已删除' : activityStatusLabels[activity.status] }}</span>
      </header>
      <p class="service-body">{{ activity.description }}</p>
      <dl class="service-facts">
        <div><dt>开始时间</dt><dd>{{ serviceTimestamp(activity.startsAt) }}</dd></div>
        <div><dt>结束时间</dt><dd>{{ serviceTimestamp(activity.endsAt) }}</dd></div>
        <div><dt>报名截止</dt><dd>{{ serviceTimestamp(activity.signupDeadline) }}</dd></div>
        <div><dt>已报名</dt><dd>{{ activity.enrolledCount }} / {{ activity.capacity }} 人</dd></div>
        <div><dt>发布人</dt><dd>{{ activity.organizer }}</dd></div>
      </dl>
      <div class="service-actions">
        <template v-if="admin">
          <button v-if="!activity.deleted" class="button secondary" :disabled="busy" @click="edit(activity)">编辑活动</button>
          <button class="button secondary" :disabled="busy" @click="removeOrRestore(activity)">{{ activity.deleted ? '恢复' : '删除' }}</button>
          <button class="button secondary" :disabled="busy" @click="showRoster(activity)">报名名单</button>
        </template>
        <template v-else>
          <span v-if="activity.myEnrollment !== 'NONE'" class="service-tag" :data-state="activity.myEnrollment">
            {{ activity.myEnrollment === 'ENROLLED' ? '我已报名' : '我已取消' }}
          </span>
          <button v-if="activity.canEnroll" class="button primary" :disabled="busy" @click="enroll(activity, true)">报名参加</button>
          <button v-if="activity.canCancel" class="button secondary" :disabled="busy" @click="enroll(activity, false)">取消报名</button>
        </template>
      </div>
    </article>
  </div>

  <dialog ref="dialog" class="confirm-dialog service-roster" aria-labelledby="roster-title" @close="activeRoster = undefined">
    <div class="service-card">
      <div class="service-card-heading">
        <div><h2 id="roster-title">报名名单</h2><p>{{ activeRoster?.name }}</p></div>
        <button class="icon-button" type="button" aria-label="关闭报名名单" @click="dialog?.close()"><X :size="20" /></button>
      </div>
      <p v-if="rosterError" class="form-error" role="alert">{{ rosterError }}</p>
      <p v-else-if="!roster" role="status">正在读取报名名单…</p>
      <p v-else-if="!roster.length" class="muted">暂无报名记录。</p>
      <table v-else class="data-table">
        <thead><tr><th>学生</th><th>报名时间</th><th>状态</th><th>操作</th></tr></thead>
        <tbody><tr v-for="row in roster" :key="row.id"><td>{{ row.studentName }}</td><td>{{ serviceTimestamp(row.registeredAt) }}</td><td>{{ row.active ? '已报名' : '已取消' }}</td><td><button v-if="row.active" class="button secondary" :disabled="busy" @click="cancelEnrollment(row)">取消报名</button></td></tr></tbody>
      </table>
    </div>
  </dialog>
</template>
