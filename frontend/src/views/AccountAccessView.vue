<script setup lang="ts">
import { ref } from 'vue'
import { request } from '../api'

const username = ref('')
const displayName = ref('')
const email = ref('')
const password = ref('')
const confirmation = ref('')
const busy = ref(false)
const error = ref('')
const complete = ref(false)
async function submit() {
  if (busy.value) return
  error.value = ''
  const account = username.value.trim()
  if (!/^[a-zA-Z0-9_.-]{3,40}$/.test(account)) {
    error.value = '账号需为 3 至 40 位字母、数字、点、下划线或短横线'
    return
  }
  if (!displayName.value.trim()) {
    error.value = '请输入昵称'
    return
  }
  if (email.value.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.value.trim())) {
    error.value = '请输入有效的邮箱地址'
    return
  }
  if (password.value.length < 8 || password.value.length > 64) {
    error.value = '密码长度应为 8 至 64 个字符'
    return
  }
  if (!confirmation.value) {
    error.value = '请再次输入密码'
    return
  }
  if (password.value !== confirmation.value) {
    error.value = '两次输入的密码不一致'
    return
  }
  busy.value = true
  try {
    await request('/auth/register', {
      method: 'POST',
      body: JSON.stringify({ username: account, displayName: displayName.value.trim(), email: email.value.trim(), password: password.value }),
    })
    complete.value = true
    password.value = ''
    confirmation.value = ''
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="account-access">
    <section class="panel account-access-card">
      <img class="login-emblem" src="/sdu-emblem.png" width="52" height="52" alt="山东大学" />
      <h1>注册学生账号</h1>
      <div v-if="complete" role="status">
        <p class="profile-success">注册成功，请使用新账号登录。</p>
        <RouterLink class="button primary" to="/login">返回登录</RouterLink>
      </div>
      <template v-else>
        <form class="account-form" :aria-busy="busy" novalidate @submit.prevent="submit">
          <label class="form-field">账号<input v-model="username" required minlength="3" maxlength="40" autocomplete="username" /></label>
          <p class="profile-hint">账号为 3 至 40 位，可使用字母、数字、点、下划线或短横线。</p>
          <label class="form-field">昵称<input v-model="displayName" required maxlength="40" autocomplete="name" /></label>
          <label class="form-field">邮箱（选填）<input v-model="email" type="email" maxlength="254" autocomplete="email" /></label>
          <label class="form-field">密码<input v-model="password" required type="password" minlength="8" maxlength="64" autocomplete="new-password" /></label>
          <label class="form-field">确认密码<input v-model="confirmation" required type="password" minlength="8" maxlength="64" autocomplete="new-password" /></label>
          <p v-if="error" role="alert" class="form-error">{{ error }}</p>
          <div class="account-form-actions">
            <button class="button primary" type="submit" :disabled="busy">注册</button>
            <RouterLink class="text-link" to="/login">返回登录</RouterLink>
          </div>
        </form>
      </template>
    </section>
  </div>
</template>
