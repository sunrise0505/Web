<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, ShieldCheck, UserRound } from 'lucide-vue-next'
import { login, notify } from '../state'
import { request } from '../api'
const showHelp = ref(false)
const resetUsername = ref('')
const resetBusy = ref(false)
const resetMessage = ref('')
async function requestReset() {
  resetMessage.value = ''
  if (!/^[a-zA-Z0-9_.-]{3,40}$/.test(resetUsername.value.trim())) {
    resetMessage.value = '请输入有效的账号'
    return
  }
  resetBusy.value = true
  try {
    await request('/auth/password-reset-request', { method: 'POST', body: JSON.stringify({ username: resetUsername.value.trim() }) })
    resetMessage.value = '申请已提交。如果账号存在，管理员将收到申请。请联系管理员确认处理结果。'
  } catch (e) {
    resetMessage.value = (e as Error).message
  } finally {
    resetBusy.value = false
  }
}
const username = ref('admin'),
  password = ref('Admin123!'),
  busy = ref(false),
  error = ref(''),
  router = useRouter()
function choose(role: string) {
  username.value = role
  password.value = role === 'admin' ? 'Admin123!' : 'Student123!'
  error.value = ''
}
async function submit() {
  busy.value = true
  error.value = ''
  try {
    await login(username.value, password.value)
    await router.push('/')
    if (password.value === '123456') notify('密码已重置，请尽快在个人资料中修改密码')
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="login-page">
    <section class="login-form-side">
      <div class="login-form-wrap">
        <img class="login-emblem" src="/sdu-emblem.png" width="60" height="60" alt="" />
        <h1>山东大学校园体育服务平台</h1>
        <div class="login-role-switch">
          <button type="button" :class="{ selected: username === 'admin' }" @click="choose('admin')">
            <ShieldCheck :size="17" />管理员</button
          ><button type="button" :class="{ selected: username === 'student' }" @click="choose('student')">
            <UserRound :size="17" />学生
          </button>
        </div>
        <form @submit.prevent="submit">
          <label class="form-field"
            >账号<input
              v-model="username"
              name="username"
              autocomplete="username"
              required
              placeholder="请输入账号" /></label
          ><label class="form-field"
            >密码<input
              v-model="password"
              name="password"
              type="password"
              autocomplete="current-password"
              required
              placeholder="请输入密码"
          /></label>
          <p v-if="error" class="form-error" role="alert">{{ error }}</p>
          <button class="button primary login-submit" :disabled="busy">
            {{ busy ? '正在登录…' : '登录' }}<ArrowRight :size="18" />
          </button>
        </form>
        <nav class="login-project-links" aria-label="账号与课程项目">
          <RouterLink class="text-link" to="/register">注册账号</RouterLink>
          <button type="button" class="text-link forgot-link" @click="showHelp = !showHelp">忘记密码</button>
          <RouterLink class="text-link" to="/project">项目展示</RouterLink>
          <RouterLink class="text-link" to="/team">团队成员</RouterLink>
        </nav>
        <form v-if="showHelp" class="reset-request" @submit.prevent="requestReset">
          <label class="form-field">需要重置的账号<input v-model="resetUsername" maxlength="40" placeholder="请输入学生账号" /></label>
          <p class="profile-hint">提交后请联系管理员核实身份并确认处理结果。</p>
          <button class="button secondary" type="submit" :disabled="resetBusy">提交密码重置申请</button>
          <p v-if="resetMessage" role="status" class="profile-hint">{{ resetMessage }}</p>
        </form>
      </div>
    </section>
  </div>
</template>

<style scoped>
.reset-request { margin-top: 18px; display: grid; gap: 10px; }
.forgot-link { border: 0; padding: 0; background: transparent; cursor: pointer; font-family: inherit; }
</style>
