<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ClipboardList, Plus } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { repairStatusLabels, serviceTimestamp } from '../campus-services'
import type { RepairStatus, RepairTicket } from '../campus-services'
import { campuses } from '../types'
import type { Venue } from '../types'

const admin = computed(() => user.value?.role === 'ADMIN')
const venues = ref<Venue[]>([])
const tickets = ref<RepairTicket[]>([])
const venuesByCampus = computed(() => {
  const names = [...campuses, ...venues.value.map(venue => venue.campus).filter(name => !campuses.includes(name))]
  return [...new Set(names)].map(name => ({
    name,
    venues: venues.value.filter(venue => venue.campus === name)
      .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN')),
  })).filter(group => group.venues.length > 0)
})
const form = reactive({ venueId: 0, title: '', category: '设施损坏', description: '' })
const categories = ['设施损坏', '照明故障', '场地卫生', '其他问题']
const filter = ref<RepairStatus | ''>('')
const keyword = ref('')
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const formOpen = ref(false)
const resolving = ref<number>()
const result = ref('')

const filtered = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return tickets.value.filter(ticket =>
    (!filter.value || ticket.status === filter.value) &&
    [ticket.title, ticket.venueName, ticket.campus, ticket.reporterName].some(text => text.toLowerCase().includes(term)),
  )
})

async function load() {
  tickets.value = await request<RepairTicket[]>(admin.value ? '/api/admin/repairs' : '/api/repairs')
}

onMounted(async () => {
  try {
    const [, venueList] = await Promise.all([load(), admin.value ? Promise.resolve([]) : request<Venue[]>('/api/venues')])
    venues.value = venueList
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
})

async function save(path: string, message: string, body?: object) {
  if (busy.value) return false
  busy.value = true
  try {
    await request(path, { method: 'POST', body: body ? JSON.stringify(body) : undefined })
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

async function submit() {
  if (await save('/api/repairs', '工单已提交', form)) {
    form.title = ''
    form.description = ''
    formOpen.value = false
    filter.value = ''
    keyword.value = ''
  }
}

async function complete(id: number) {
  if (await save(`/api/admin/repairs/${id}/resolve`, '工单已完结', { result: result.value })) {
    resolving.value = undefined
    result.value = ''
  }
}
</script>

<template>
  <div class="page-heading">
    <h1>场馆报修</h1>
    <button v-if="!admin" class="button primary" type="button" @click="formOpen = !formOpen">
      <Plus :size="17" />{{ formOpen ? '关闭表单' : '提交报修' }}
    </button>
  </div>
  <form v-if="formOpen && !admin" class="panel service-form" @submit.prevent="submit">
    <h2>新建报修工单</h2>
    <div class="service-form-grid">
      <label class="form-field">场馆
        <select v-model="form.venueId" required>
          <option disabled :value="0">选择场馆</option>
          <optgroup v-for="group in venuesByCampus" :key="group.name" :label="group.name">
            <option v-for="venue in group.venues" :key="venue.id" :value="venue.id">{{ venue.name }}</option>
          </optgroup>
        </select>
      </label>
      <label class="form-field">问题类型<select v-model="form.category"><option v-for="item in categories" :key="item">{{ item }}</option></select></label>
    </div>
    <label class="form-field">工单标题<input v-model.trim="form.title" required maxlength="80" /></label>
    <label class="form-field">问题说明<textarea v-model.trim="form.description" required rows="3" maxlength="600" /></label>
    <div class="service-actions"><button class="button primary" type="submit" :disabled="busy || !form.venueId">提交工单</button></div>
  </form>

  <div class="service-filters">
    <label class="form-field">搜索工单<input v-model="keyword" type="search" placeholder="标题、场馆或姓名" /></label>
    <label class="form-field">工单状态
      <select v-model="filter"><option value="">全部状态</option><option v-for="(label, status) in repairStatusLabels" :key="status" :value="status">{{ label }}</option></select>
    </label>
  </div>
  <p v-if="loading" role="status">正在读取工单…</p>
  <p v-else-if="error" class="form-error" role="alert">{{ error }}</p>
  <div v-else-if="!filtered.length" class="panel empty-state"><ClipboardList :size="28" /><strong>暂无匹配的工单</strong></div>
  <div v-else class="service-list">
    <article v-for="ticket in filtered" :key="ticket.id" class="panel service-card">
      <header class="service-card-heading">
        <div><h2>{{ ticket.title }}</h2><p>{{ ticket.campus }} · {{ ticket.venueName }} · {{ ticket.category }}</p></div>
        <span class="service-tag" :data-state="ticket.status">{{ repairStatusLabels[ticket.status] }}</span>
      </header>
      <p class="service-body">{{ ticket.description }}</p>
      <dl class="service-facts">
        <div><dt>报修人</dt><dd>{{ ticket.reporterName }}</dd></div>
        <div><dt>提交时间</dt><dd>{{ serviceTimestamp(ticket.createdAt) }}</dd></div>
        <div v-if="ticket.handlerName"><dt>办理人</dt><dd>{{ ticket.handlerName }}</dd></div>
        <div v-if="ticket.status !== 'SUBMITTED'"><dt>最近更新</dt><dd>{{ serviceTimestamp(ticket.updatedAt) }}</dd></div>
      </dl>
      <div v-if="ticket.result" class="service-note"><strong>处理结果</strong><p>{{ ticket.result }}</p></div>
      <div class="service-actions">
        <button v-if="admin && ticket.status === 'SUBMITTED'" class="button primary" :disabled="busy" @click="save(`/api/admin/repairs/${ticket.id}/accept`, '工单已受理')">受理</button>
        <button v-if="admin && ticket.status === 'PROCESSING' && resolving !== ticket.id" class="button secondary" :disabled="busy" @click="resolving = ticket.id; result = ''">填写处理结果</button>
        <button v-if="!admin && ticket.status === 'SUBMITTED'" class="button secondary" :disabled="busy" @click="save(`/api/repairs/${ticket.id}/cancel`, '工单已撤回')">撤回工单</button>
      </div>
      <form v-if="admin && resolving === ticket.id && ticket.status === 'PROCESSING'" class="service-inline-form" @submit.prevent="complete(ticket.id)">
        <label class="form-field">处理结果<textarea v-model.trim="result" required rows="2" maxlength="500" /></label>
        <div class="service-actions">
          <button class="button primary" type="submit" :disabled="busy">确认完成</button>
          <button class="button secondary" type="button" :disabled="busy" @click="resolving = undefined">取消</button>
        </div>
      </form>
    </article>
  </div>
</template>
