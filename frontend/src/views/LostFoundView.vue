<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { latestLostId, markLostSeen, positiveId, seenLostId } from '../community'
import { Plus, Search } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { localDate, venueLocation } from '../types'
import type { Venue } from '../types'
import { serviceTimestamp } from '../campus-services'

const kinds = { LOST: '寻物', FOUND: '拾获' }
const states = { OPEN: '待处理', RETURNED: '已找回', CLOSED: '已关闭' }
const claimStates = { PENDING: '待核验', ACCEPTED: '已确认', REJECTED: '未通过' }
interface Item {
  id: number; venueId: number; venueName: string; campus: string; kind: keyof typeof kinds
  state: keyof typeof states; title: string; description: string; occurrenceDate: string
  mine: boolean; manage: boolean; canApply: boolean
}
interface Claim { id: number; studentName: string; proof: string; state: keyof typeof claimStates; createdAt: string }
const path = '/api/lost-found'
const route = useRoute(), router = useRouter()
const linkedId = computed(() => positiveId(route.query.itemId))
const newItems = ref(new Set<number>())
const venues = ref<Venue[]>([]), items = ref<Item[]>([]), claims = ref<Claim[]>([])
const loading = ref(true), busy = ref(false), error = ref(''), detailsError = ref('')
const loadingDetails = ref(false)
let detailsVersion = 0
const formOpen = ref(false), selected = ref<number>(), proof = ref('')
const campus = ref(''), venueFilter = ref(0), kind = ref(''), keyword = ref(''), mine = ref(false)
const form = reactive({ venueId: 0, kind: 'FOUND', title: '', description: '', occurrenceDate: localDate() })
const campusNames = computed(() => [...new Set([...venues.value, ...items.value].map(v => v.campus))])
const filterVenues = computed(() => [...new Map(items.value.filter(item => !campus.value || item.campus === campus.value)
  .map(item => [item.venueId, item.venueName])).entries()])
const filtered = computed(() => linkedId.value
  ? items.value.filter(item => item.id === linkedId.value)
  : items.value.filter(item =>
  (!campus.value || item.campus === campus.value) && (!venueFilter.value || item.venueId === venueFilter.value) &&
  (!kind.value || item.kind === kind.value) && (!mine.value || item.mine) &&
  `${item.title} ${item.description} ${item.venueName}`.toLowerCase().includes(keyword.value.trim().toLowerCase())))

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [entries, directory] = await Promise.all([request<Item[]>(path), request<Venue[]>('/api/venues')])
    items.value = entries
    venues.value = directory
    if (!linkedId.value) {
      const fresh = entries.filter(item => !item.mine && item.state === 'OPEN' && item.id > seenLostId.value)
      newItems.value = new Set(fresh.map(item => item.id))
      markLostSeen(fresh.reduce((max, item) => Math.max(max, item.id), 0))
    }
  } catch (e) { error.value = (e as Error).message }
  finally { loading.value = false }
}
async function details(id: number) {
  const version = ++detailsVersion
  selected.value = id
  claims.value = []
  proof.value = ''
  detailsError.value = ''
  loadingDetails.value = true
  try {
    const result = await request<Claim[]>(`${path}/${id}/claims`)
    if (selected.value === id && detailsVersion === version) claims.value = result
  } catch (e) {
    if (selected.value === id && detailsVersion === version) detailsError.value = (e as Error).message
  } finally {
    if (detailsVersion === version) loadingDetails.value = false
  }
}
async function post(url: string, message: string, body?: object) {
  if (busy.value) return false
  busy.value = true
  try {
    await request(url, { method: 'POST', body: body ? JSON.stringify(body) : undefined })
    notify(message)
    await load()
    if (selected.value !== undefined) await details(selected.value)
    return true
  } catch (e) { notify((e as Error).message, true); return false }
  finally { busy.value = false }
}
async function publish() {
  if (await post(path, '失物信息已发布', form)) {
    form.title = ''
    form.description = ''
    formOpen.value = false
  }
}
async function showLatest() {
  if (linkedId.value) await router.replace({ path: '/lost-found' })
  campus.value = kind.value = keyword.value = ''
  venueFilter.value = 0
  mine.value = false
  selected.value = undefined
  await load()
}
onMounted(async () => {
  await load()
  const id = linkedId.value
  if (id && items.value.some(item => item.id === id)) await details(id)
})
</script>

<template>
  <div class="page-heading">
    <h1>场馆失物招领</h1>
    <button v-if="linkedId" class="button secondary" :disabled="busy" @click="showLatest">查看全部失物</button>
    <button v-else-if="user?.role === 'STUDENT'" class="button primary" @click="formOpen = !formOpen">
      <Plus :size="17" />{{ formOpen ? '关闭表单' : '发布失物信息' }}
    </button>
  </div>
  <form v-if="formOpen" class="panel service-form" @submit.prevent="publish">
    <h2>发布失物信息</h2>
    <div class="service-form-grid">
      <label class="form-field">信息类型<select v-model="form.kind"><option value="FOUND">拾获物品</option><option value="LOST">寻找物品</option></select></label>
      <label class="form-field">发生日期<input v-model="form.occurrenceDate" type="date" :max="localDate()" required /></label>
    </div>
    <label class="form-field">场馆<select v-model="form.venueId" required>
      <option :value="0" disabled>请选择场馆</option>
      <option v-for="venue in venues" :key="venue.id" :value="venue.id">{{ venueLocation(venue) }} · {{ venue.name }}</option>
    </select></label>
    <label class="form-field">物品名称<input v-model.trim="form.title" required maxlength="80" /></label>
    <label class="form-field">公开说明<textarea v-model.trim="form.description" required maxlength="600" rows="3" placeholder="写明发现或遗失的大概位置，保留可核验的细节" /></label>
    <button class="button primary" :disabled="busy || !form.venueId">确认发布</button>
  </form>
  <button v-if="!loading && latestLostId > seenLostId" type="button" class="button secondary lost-refresh" :disabled="busy" @click="showLatest">有新的失物信息，点击查看</button>
  <div v-if="!linkedId" class="service-filters">
    <label class="form-field">搜索物品<input v-model="keyword" type="search" /></label>
    <label class="form-field">校区<select v-model="campus" @change="venueFilter = 0"><option value="">全部校区</option><option v-for="name in campusNames" :key="name">{{ name }}</option></select></label>
    <label class="form-field">场馆<select v-model="venueFilter"><option :value="0">全部场馆</option><option v-for="[id, name] in filterVenues" :key="id" :value="id">{{ name }}</option></select></label>
    <label class="form-field">类型<select v-model="kind"><option value="">全部类型</option><option v-for="(label, value) in kinds" :key="value" :value="value">{{ label }}</option></select></label>
    <label v-if="user?.role === 'STUDENT'"><input v-model="mine" type="checkbox" /> 仅看我发布的</label>
  </div>
  <p v-if="loading" role="status">正在读取失物信息…</p>
  <div v-else-if="error" class="error-state" role="alert">{{ error }}<button class="button secondary" @click="load">重试</button></div>
  <div v-else-if="!filtered.length" class="panel empty-state"><Search :size="28" /><strong>暂无匹配的失物信息</strong></div>
  <div v-else class="service-list">
    <article v-for="item in filtered" :key="item.id" class="panel service-card">
      <header class="service-card-heading">
        <div><h2>{{ item.title }} <span v-if="newItems.has(item.id)" class="service-tag" data-state="OPEN">新发布</span></h2><p>{{ kinds[item.kind] }} · {{ item.campus }} · {{ item.venueName }} · {{ item.occurrenceDate }}</p></div>
        <span class="service-tag" :data-state="item.state">{{ states[item.state] }}</span>
      </header>
      <p class="service-body">{{ item.description }}</p>
      <div class="service-actions">
        <button class="button secondary" :disabled="busy" @click="selected === item.id ? selected = undefined : details(item.id)">
          {{ selected === item.id ? '收起详情' : item.manage ? '处理申请与线索' : '查看申请与线索' }}
        </button>
        <button v-if="item.manage && item.state === 'OPEN'" class="button secondary" :disabled="busy" @click="post(`${path}/${item.id}/close`, '记录已关闭')">关闭记录</button>
      </div>
      <div v-if="selected === item.id" class="service-inline-form">
        <p v-if="loadingDetails" role="status">正在读取申请…</p>
        <p v-else-if="detailsError" class="form-error" role="alert">{{ detailsError }} <button class="button secondary" @click="details(item.id)">重试</button></p>
        <p v-else-if="!claims.length" class="muted">暂无可查看的申请或线索。</p>
        <ul v-else class="service-list service-entry-list">
          <li v-for="claim in claims" :key="claim.id" class="service-note">
            <strong>{{ claim.studentName }} · {{ claimStates[claim.state] }}</strong>
            <span class="muted"> · {{ serviceTimestamp(claim.createdAt) }}</span>
            <p>{{ claim.proof }}</p>
            <div v-if="item.manage && item.state === 'OPEN' && claim.state === 'PENDING'" class="service-actions">
              <button class="button primary" :disabled="busy" @click="post(`${path}/${item.id}/claims/${claim.id}/decision`, '已确认找回', { accept: true })">确认找回</button>
              <button class="button secondary" :disabled="busy" @click="post(`${path}/${item.id}/claims/${claim.id}/decision`, '已拒绝申请', { accept: false })">拒绝</button>
            </div>
          </li>
        </ul>
        <form v-if="item.canApply && !loadingDetails && !detailsError && !claims.length" @submit.prevent="post(`${path}/${item.id}/claims`, '提交成功', { proof })">
          <label class="form-field">{{ item.kind === 'FOUND' ? '认领核验说明' : '寻找线索' }}
            <textarea v-model.trim="proof" rows="2" required maxlength="600" placeholder="仅你、发布者和管理员可见" />
          </label>
          <button class="button primary" :disabled="busy || !proof">{{ item.kind === 'FOUND' ? '申请认领' : '提交线索' }}</button>
        </form>
      </div>
    </article>
  </div>
</template>

<style scoped>
.lost-refresh { margin-bottom: 14px; }
</style>
