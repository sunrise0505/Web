<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, ShieldCheck, UserRound } from 'lucide-vue-next'
import { login, notify } from '../state'
import { request } from '../api'
const showHelp = ref(false)
type RecoveryStep = 'send' | 'verify' | 'done'
const recoveryStep = ref<RecoveryStep>('send')
const resetUsername = ref('')
const resetCode = ref('')
const resetPassword = ref('')
const resetConfirmation = ref('')
const resetBusy = ref(false)
const resetMessage = ref('')
const resetError = ref('')
const demoCode = ref('')
const maskedEmail = ref('')
const accountPattern = /^[a-zA-Z0-9_.-]{3,40}$/
const codePattern = /^\d{6}$/

async function sendCode() {
  if (resetBusy.value) return
  resetError.value = ''
  resetMessage.value = ''
  const account = resetUsername.value.trim()
  if (!accountPattern.test(account)) {
    resetError.value = '请输入有效的账号'
    return
  }
  resetBusy.value = true
  try {
    const result = await request<{ message: string; demoCode?: string; maskedEmail?: string }>(
      '/auth/recovery/send-code',
      { method: 'POST', body: JSON.stringify({ username: account }) },
    )
    resetMessage.value = result.message
    demoCode.value = result.demoCode ?? ''
    maskedEmail.value = result.maskedEmail ?? ''
    resetCode.value = ''
    resetPassword.value = ''
    resetConfirmation.value = ''
    recoveryStep.value = 'verify'
  } catch (e) {
    resetError.value = (e as Error).message
  } finally {
    resetBusy.value = false
  }
}

async function requestAdminReset() {
  if (resetBusy.value) return
  resetError.value = ''
  resetMessage.value = ''
  const account = resetUsername.value.trim()
  if (!accountPattern.test(account)) {
    resetError.value = '请输入有效的学生账号'
    return
  }
  resetBusy.value = true
  try {
    await request('/auth/password-reset-request', {
      method: 'POST',
      body: JSON.stringify({ username: account }),
    })
    resetMessage.value = '如果账号存在，申请已提交给管理员。请联系管理员确认处理结果。'
  } catch (e) {
    resetError.value = (e as Error).message
  } finally {
    resetBusy.value = false
  }
}

async function confirmReset() {
  if (resetBusy.value) return
  resetError.value = ''
  const code = resetCode.value.trim()
  if (!codePattern.test(code)) {
    resetError.value = '请输入 6 位数字验证码'
    return
  }
  if (resetPassword.value.length < 8 || resetPassword.value.length > 64) {
    resetError.value = '新密码长度应为 8 至 64 个字符'
    return
  }
  if (resetPassword.value !== resetConfirmation.value) {
    resetError.value = '两次输入的密码不一致'
    return
  }
  resetBusy.value = true
  try {
    await request('/auth/recovery/reset', {
      method: 'POST',
      body: JSON.stringify({
        username: resetUsername.value.trim(),
        code,
        newPassword: resetPassword.value,
      }),
    })
    demoCode.value = ''
    resetMessage.value = '密码已重置，请使用新密码登录。'
    recoveryStep.value = 'done'
  } catch (e) {
    resetError.value = (e as Error).message
  } finally {
    resetBusy.value = false
  }
}

function restartRecovery() {
  recoveryStep.value = 'send'
  resetMessage.value = ''
  resetError.value = ''
  demoCode.value = ''
  maskedEmail.value = ''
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
        <div v-if="showHelp" class="reset-request">
          <form v-if="recoveryStep === 'send'" @submit.prevent="sendCode">
            <label class="form-field"
              >需要重置的账号<input
                v-model="resetUsername"
                maxlength="40"
                autocomplete="username"
                placeholder="请输入学生账号"
            /></label>
            <p class="profile-hint">
              可使用验证码重置，或向管理员提交申请。申请后请联系管理员确认身份和处理结果。
            </p>
            <button class="button secondary" type="submit" :disabled="resetBusy">
              {{ resetBusy ? '正在发送…' : '获取验证码' }}
            </button>
            <button class="button secondary" type="button" :disabled="resetBusy" @click="requestAdminReset">
              向管理员提交重置申请
            </button>
          </form>
          <form v-else-if="recoveryStep === 'verify'" @submit.prevent="confirmReset">
            <p v-if="maskedEmail" class="profile-hint">验证码已发送至 {{ maskedEmail }}</p>
            <p v-if="demoCode" class="reset-demo" role="status">
              演示环境验证码：<strong>{{ demoCode }}</strong>
            </p>
            <label class="form-field"
              >验证码<input
                v-model="resetCode"
                inputmode="numeric"
                maxlength="6"
                autocomplete="one-time-code"
                placeholder="请输入 6 位数字"
            /></label>
            <label class="form-field"
              >新密码<input
                v-model="resetPassword"
                type="password"
                maxlength="64"
                autocomplete="new-password"
                placeholder="8 至 64 个字符"
            /></label>
            <label class="form-field"
              >确认新密码<input
                v-model="resetConfirmation"
                type="password"
                maxlength="64"
                autocomplete="new-password"
                placeholder="再次输入新密码"
            /></label>
            <button class="button secondary" type="submit" :disabled="resetBusy">
              {{ resetBusy ? '正在重置…' : '重置密码' }}
            </button>
            <button type="button" class="text-link forgot-link" @click="restartRecovery">
              换一个账号
            </button>
            <button type="button" class="text-link forgot-link" :disabled="resetBusy" @click="requestAdminReset">
              无法获取验证码？向管理员提交申请
            </button>
          </form>
          <p v-else class="profile-hint">{{ resetMessage }}</p>
          <p v-if="resetError" class="form-error" role="alert">{{ resetError }}</p>
          <p v-if="recoveryStep !== 'done' && resetMessage" role="status" class="profile-hint">
            {{ resetMessage }}
          </p>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.reset-request { margin-top: 18px; display: grid; gap: 10px; }
.reset-request form { display: grid; gap: 10px; }
.reset-demo {
  margin: 0;
  padding: 9px 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 7px;
  background: var(--green-soft);
  color: var(--green-strong);
}
.reset-demo strong { font-size: 17px; letter-spacing: 0.12em; }
.forgot-link { border: 0; padding: 0; background: transparent; cursor: pointer; font-family: inherit; justify-self: start; }
</style>
