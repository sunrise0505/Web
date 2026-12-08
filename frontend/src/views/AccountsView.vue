<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { request } from '../api'
import { notify, user } from '../state'
import type { User } from '../types'

interface Account {
  id: number
  username: string
  displayName: string
  role: User['role']
  email: string | null
  resetStatus: 'NONE' | 'PENDING' | 'RESOLVED'
}

const accounts = ref<Account[]>([])
const drafts = ref<Record<number, User['role']>>({})
const query = ref('')
const loading = ref(true)
const busy = ref<number>()
const error = ref('')
const filtered = computed(() => {
  const term = query.value.trim().toLowerCase()
  return accounts.value.filter(account => [account.username, account.displayName, account.email]
    .some(value => value?.toLowerCase().includes(term)))
})

async function load() {
  accounts.value = await request<Account[]>('/api/admin/users')
  drafts.value = Object.fromEntries(accounts.value.map(account => [account.id, account.role]))
}

async function save(account: Account) {
  if (busy.value !== undefined || drafts.value[account.id] === account.role) return
  busy.value = account.id
  try {
    await request(`/api/admin/users/${account.id}/role`, { method: 'PUT', body: JSON.stringify({ role: drafts.value[account.id] }) })
    await load()
    notify('角色已保存，该账号重新登录后生效')
  } catch (e) {
    notify((e as Error).message, true)
  } finally {
    busy.value = undefined
  }
}

async function resetPassword(account: Account) {
  if (busy.value !== undefined) return
  if (!window.confirm(`确认将 ${account.username} 的临时密码重置为 123456？已绑定邮箱的学生可自行获取验证码重置，无需使用这里的人工兜底。`)) return
  busy.value = account.id
  try {
    await request(`/api/admin/users/${account.id}/reset-password`, { method: 'POST' })
    await load()
    notify('临时密码已重置为 123456，请通知学生登录后尽快修改密码')
  } catch (e) {
    notify((e as Error).message, true)
  } finally {
    busy.value = undefined
  }
}

onMounted(async () => {
  try {
    await load()
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="page-heading">
    <h1>用户管理</h1>
    <label class="form-field user-query">搜索用户<input v-model="query" type="search" placeholder="账号、显示名称或邮箱" /></label>
  </div>
  <p v-if="loading" role="status">正在加载用户…</p>
  <p v-else-if="error" role="alert" class="form-error">{{ error }}</p>
  <section v-else class="panel table-scroll">
    <p v-if="!filtered.length" class="page-note">暂无匹配账号。</p>
    <table v-else class="data-table">
      <thead><tr><th>账号</th><th>显示名称</th><th>邮箱</th><th>角色</th><th>密码申请</th><th>操作</th></tr></thead>
      <tbody>
        <tr v-for="account in filtered" :key="account.id">
          <td>{{ account.username }}</td>
          <td>{{ account.displayName }}</td>
          <td>{{ account.email || '—' }}</td>
          <td>
            <select v-model="drafts[account.id]" class="role-select" :aria-label="`${account.username} 的角色`" :disabled="account.id === user?.id || busy !== undefined">
              <option value="STUDENT">学生</option>
              <option value="ADMIN">管理员</option>
            </select>
          </td>
          <td>{{ account.resetStatus === 'PENDING' ? '待处理' : account.resetStatus === 'RESOLVED' ? '已处理' : '—' }}</td>
          <td>
            <span v-if="account.id === user?.id" class="muted">当前账号</span>
            <template v-else>
              <button class="button secondary" type="button" :disabled="busy !== undefined || drafts[account.id] === account.role" @click="save(account)">保存角色</button>
              <button v-if="account.role === 'STUDENT'" class="button secondary" type="button" :disabled="busy !== undefined" @click="resetPassword(account)">重置临时密码</button>
            </template>
          </td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
