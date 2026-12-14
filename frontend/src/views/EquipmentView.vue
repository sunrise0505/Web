<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { positiveId } from '../community'
import { Package, Plus } from 'lucide-vue-next'
import { request } from '../api'
import { notify, user } from '../state'
import { loanStatusLabels, serviceTimestamp } from '../campus-services'
import type { EquipmentItem, Loan, LoanStatus } from '../campus-services'
import { localDate } from '../types'
import type { Venue } from '../types'

const admin = computed(() => user.value?.role === 'ADMIN')
const inventory = ref<EquipmentItem[]>([])
const showDeleted = ref(false)
const loans = ref<Loan[]>([])
const venues = ref<Venue[]>([])
const pickup = ref(0)
const quantities = ref<Record<number, number>>({})
const loanForm = reactive({ purpose: '', dueDate: localDate() })
const itemForm = reactive({ venueId: 0, name: '', description: '', stock: 1, enabled: true })
const showItemForm = ref(false)
const editing = ref<number>()
const route = useRoute()
const router = useRouter()
const linkedLoan = computed(() => positiveId(route.query.loanId))
const tab = ref<'catalog' | 'loans'>(linkedLoan.value ? 'loans' : 'catalog')
const loanFilter = ref<LoanStatus | ''>('')
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const pickupChoices = computed(() => Array.from(new Map(inventory.value.map(item => [
  item.venueId, { id: item.venueId, label: `${item.campus} · ${item.venueName}` },
])).values()))
const catalog = computed(() => inventory.value.filter(item => admin.value || item.venueId === pickup.value))
const selected = computed(() => catalog.value.filter(item => quantities.value[item.id] > 0))
const filteredLoans = computed(() => loans.value.filter(loan =>
  linkedLoan.value ? loan.id === linkedLoan.value : !loanFilter.value || loan.status === loanFilter.value,
))

function switchTab(next: 'catalog' | 'loans') {
  if (linkedLoan.value) void router.replace({ path: '/equipment' })
  tab.value = next
}

async function load() {
  const [items, records] = await Promise.all([
    request<EquipmentItem[]>(admin.value ? `/api/admin/equipment?includeDeleted=${showDeleted.value}` : '/api/equipment'),
    request<Loan[]>(admin.value ? '/api/admin/equipment-loans' : '/api/equipment-loans'),
  ])
  inventory.value = items
  loans.value = records
  if (!pickupChoices.value.some(choice => choice.id === pickup.value)) pickup.value = pickupChoices.value[0]?.id ?? 0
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

function editItem(item?: EquipmentItem) {
  editing.value = item?.id
  Object.assign(itemForm, item ? {
    venueId: item.venueId, name: item.name, description: item.description, stock: item.stock, enabled: item.enabled,
  } : { venueId: 0, name: '', description: '', stock: 1, enabled: true })
  showItemForm.value = true
}

async function execute(action: () => Promise<unknown>, success: string) {
  if (busy.value) return false
  busy.value = true
  try {
    await action()
    notify(success)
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

async function saveItem() {
  const id = editing.value
  if (await execute(() => request(id ? `/api/admin/equipment/${id}` : '/api/admin/equipment', {
    method: id ? 'PUT' : 'POST', body: JSON.stringify(itemForm),
  }), '器材已保存')) showItemForm.value = false
}

async function removeOrRestore(item: EquipmentItem) {
  if (!item.deleted && !window.confirm(`确认删除 ${item.name}？有未完成借用单时无法删除。`)) return
  await execute(() => request(`/api/admin/equipment/${item.id}${item.deleted ? '/restore' : ''}`, { method: item.deleted ? 'POST' : 'DELETE' }), item.deleted ? '器材已恢复' : '器材已删除')
}
async function submitLoan() {
  const items = selected.value.map(item => ({ equipmentId: item.id, quantity: quantities.value[item.id] }))
  if (await execute(() => request('/api/equipment-loans', {
    method: 'POST', body: JSON.stringify({ ...loanForm, items }),
  }), '借用申请已提交')) {
    quantities.value = {}
    loanForm.purpose = ''
    loanFilter.value = ''
    tab.value = 'loans'
  }
}

function process(loan: Loan, action: 'approve' | 'reject' | 'issue' | 'return' | 'cancel' | 'request-return') {
  if (action === 'request-return' && !window.confirm(`申请归还借用单 #${loan.id} 的全部器材？请将器材交还至${loan.venueName}，由管理员清点确认。`)) return
  if (action === 'return' && !window.confirm(`确认已收齐借用单 #${loan.id} 的全部器材？确认后将恢复可借库存。`)) return
  const base = action === 'cancel' || action === 'request-return' ? '/api/equipment-loans' : '/api/admin/equipment-loans'
  const path = `${base}/${loan.id}/${action}`
  const messages = { approve: '申请已通过', reject: '申请已拒绝', issue: '器材已发放', return: '器材已归还', cancel: '申请已撤回', 'request-return': '归还申请已提交，请将器材交给管理员确认' }
  return execute(() => request(path, { method: 'POST' }), messages[action])
}
</script>

<template>
  <div class="page-heading">
    <h1>器材借还</h1>
    <button v-if="admin && tab === 'catalog'" class="button primary" :disabled="loading" @click="editItem()"><Plus :size="17" />新增器材</button>
  </div>
  <div class="service-tabs" role="group" aria-label="器材借还栏目">
    <button type="button" :aria-pressed="tab === 'catalog'" @click="switchTab('catalog')">{{ admin ? '器材库存' : '器材目录' }}</button>
    <button type="button" :aria-pressed="tab === 'loans'" @click="switchTab('loans')">{{ admin ? '借用单管理' : '我的借用' }}</button>
  </div>
  <p v-if="loading" role="status">正在读取器材资料…</p>
  <p v-else-if="error" role="alert" class="form-error">{{ error }}</p>
  <template v-else-if="tab === 'catalog'">
    <label v-if="admin"><input v-model="showDeleted" type="checkbox" @change="reload" /> 显示已删除</label>
    <form v-if="admin && showItemForm" class="panel service-form" @submit.prevent="saveItem">
      <h2>{{ editing ? '编辑器材' : '新建器材' }}</h2>
      <div class="service-form-grid">
        <label class="form-field">器材名称<input v-model.trim="itemForm.name" required maxlength="60" /></label>
        <label class="form-field">领用场馆
          <select v-model="itemForm.venueId" :disabled="Boolean(editing)" required>
            <option disabled :value="0">选择场馆</option>
            <option v-for="venue in venues" :key="venue.id" :value="venue.id">{{ venue.campus }} · {{ venue.name }}</option>
          </select>
        </label>
        <label class="form-field">总库存<input v-model.number="itemForm.stock" type="number" min="0" max="1000" required /></label>
        <label class="form-field">借用状态<select v-model="itemForm.enabled"><option :value="true">开放借用</option><option :value="false">暂停借用</option></select></label>
      </div>
      <label class="form-field">器材说明<textarea v-model.trim="itemForm.description" rows="2" maxlength="240" /></label>
      <div class="service-actions">
        <button class="button primary" type="submit" :disabled="busy || !itemForm.venueId">保存器材</button>
        <button class="button secondary" type="button" :disabled="busy" @click="showItemForm = false">取消</button>
      </div>
    </form>

    <div v-if="!admin && pickupChoices.length" class="service-filters">
      <label class="form-field">领用场馆
        <select v-model="pickup" @change="quantities = {}">
          <option v-for="choice in pickupChoices" :key="choice.id" :value="choice.id">{{ choice.label }}</option>
        </select>
      </label>
    </div>
    <div v-if="!catalog.length" class="panel empty-state"><Package :size="28" /><strong>暂无可展示的器材</strong></div>
    <div v-else class="service-equipment-layout" :class="{ 'with-cart': !admin }">
      <div class="service-list">
        <article v-for="item in catalog" :key="item.id" class="panel service-card">
          <header class="service-card-heading">
            <div><h2>{{ item.name }}</h2><p>{{ item.campus }} · {{ item.venueName }}</p></div>
            <span class="service-tag" :data-state="item.enabled && item.available ? 'OPEN' : 'CLOSED'">
              {{ item.deleted ? '已删除' : !item.enabled ? '暂停借用' : item.available ? '可借' : '已借完' }}
            </span>
          </header>
          <p v-if="item.description" class="service-body">{{ item.description }}</p>
          <dl class="service-facts"><div><dt>可借库存</dt><dd>{{ item.available }} / {{ item.stock }}</dd></div></dl>
          <div class="service-actions">
            <template v-if="admin">
              <button v-if="!item.deleted" class="button secondary" @click="editItem(item)">编辑器材</button>
              <button class="button secondary" :disabled="busy" @click="removeOrRestore(item)">{{ item.deleted ? '恢复' : '删除' }}</button>
            </template>
            <button v-else class="button secondary" :disabled="!item.enabled || !item.available || Boolean(quantities[item.id])" @click="quantities[item.id] = 1">
              {{ quantities[item.id] ? '已选入借用单' : '加入借用单' }}
            </button>
          </div>
        </article>
      </div>
      <form v-if="!admin" class="panel service-card service-cart" @submit.prevent="submitLoan">
        <h2>借用单</h2>
        <p v-if="!selected.length" class="muted">先选同一场馆的器材。</p>
        <div v-for="item in selected" :key="item.id" class="service-cart-item">
          <label class="form-field">{{ item.name }}的数量<input v-model.number="quantities[item.id]" type="number" required min="1" :max="item.available" /></label>
          <button class="button secondary" type="button" :aria-label="`移除${item.name}`" @click="delete quantities[item.id]">移除</button>
        </div>
        <label class="form-field">预计归还日期<input v-model="loanForm.dueDate" type="date" :min="localDate()" required /></label>
        <label class="form-field">借用用途<textarea v-model.trim="loanForm.purpose" required rows="2" maxlength="200" /></label>
        <button class="button primary" type="submit" :disabled="busy || !selected.length">提交借用申请</button>
      </form>
    </div>
  </template>

  <template v-else>
    <div class="service-filters">
      <button v-if="linkedLoan" class="button secondary" @click="switchTab('loans')">查看全部借用单</button>
      <label v-else class="form-field">借用状态<select v-model="loanFilter"><option value="">全部状态</option><option v-for="(label, status) in loanStatusLabels" :key="status" :value="status">{{ label }}</option></select></label>
    </div>
    <div v-if="!filteredLoans.length" class="panel empty-state"><Package :size="28" /><strong>暂无匹配的借用单</strong></div>
    <div v-else class="service-list">
      <article v-for="loan in filteredLoans" :key="loan.id" class="panel service-card">
        <header class="service-card-heading">
          <div><h2>借用单 #{{ loan.id }}</h2><p>{{ loan.campus }} · {{ loan.venueName }}</p></div>
          <span class="service-tag" :data-state="loan.overdue ? 'OVERDUE' : loan.status">{{ loan.overdue ? '已逾期 · ' : '' }}{{ loanStatusLabels[loan.status] }}</span>
        </header>
        <ul class="service-item-list"><li v-for="item in loan.items" :key="item.id">{{ item.name }} × {{ item.quantity }}</li></ul>
        <p class="service-body">{{ loan.purpose }}</p>
        <dl class="service-facts">
          <div><dt>借用人</dt><dd>{{ loan.borrower }}</dd></div>
          <div><dt>预计归还</dt><dd>{{ loan.dueDate }}</dd></div>
          <div v-if="loan.issuedAt"><dt>发放时间</dt><dd>{{ serviceTimestamp(loan.issuedAt) }}</dd></div>
          <div v-if="loan.returnedAt"><dt>归还时间</dt><dd>{{ serviceTimestamp(loan.returnedAt) }}</dd></div>
        </dl>
        <div class="service-actions">
          <button v-if="admin && loan.status === 'PENDING'" class="button primary" :disabled="busy" @click="process(loan, 'approve')">审核通过</button>
          <button v-if="admin && loan.status === 'APPROVED'" class="button primary" :disabled="busy" @click="process(loan, 'issue')">确认发放</button>
          <button v-if="!admin && loan.status === 'ISSUED'" class="button primary" :disabled="busy" @click="process(loan, 'request-return')">申请归还</button>
          <span v-if="!admin && loan.status === 'RETURN_REQUESTED'" class="muted">请将全部器材交还至领用场馆，等待管理员确认。</span>
          <button v-if="admin && ['ISSUED', 'RETURN_REQUESTED'].includes(loan.status)" class="button primary" :disabled="busy" @click="process(loan, 'return')">确认归还</button>
          <button v-if="admin && ['PENDING', 'APPROVED'].includes(loan.status)" class="button secondary" :disabled="busy" @click="process(loan, 'reject')">拒绝申请</button>
          <button v-if="!admin && ['PENDING', 'APPROVED'].includes(loan.status)" class="button secondary" :disabled="busy" @click="process(loan, 'cancel')">撤回申请</button>
        </div>
      </article>
    </div>
  </template>
</template>
