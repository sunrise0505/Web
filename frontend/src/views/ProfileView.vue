<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ImagePlus, Trash2 } from 'lucide-vue-next'
import { request, resetCsrf } from '../api'
import { avatarRevision, notify, user } from '../state'
import UserAvatar from '../components/UserAvatar.vue'

interface Profile {
  displayName: string
  email: string | null
  recoveryReady: boolean
}

const router = useRouter()
const profile = ref<Profile>()
const displayName = ref('')
const email = ref('')
const recoveryReady = ref(false)
const currentPassword = ref('')
const newPassword = ref('')
const pending = ref(false)
const profileError = ref('')
const securityError = ref('')
const ready = computed(() => profile.value !== undefined)

onMounted(async () => {
  try {
    const result = await request<Profile>('/api/profile')
    profile.value = result
    displayName.value = result.displayName
    email.value = result.email ?? ''
    recoveryReady.value = result.recoveryReady
  } catch (e) {
    profileError.value = (e as Error).message
  }
})

async function saveProfile() {
  if (pending.value || !ready.value) return
  pending.value = true
  profileError.value = ''
  try {
    const result = await request<Profile>('/api/profile', {
      method: 'PUT',
      body: JSON.stringify({ displayName: displayName.value.trim(), email: email.value.trim() }),
    })
    profile.value = result
    recoveryReady.value = result.recoveryReady
    if (user.value) user.value = { ...user.value, displayName: result.displayName }
    notify('个人资料已保存')
  } catch (e) {
    profileError.value = (e as Error).message
  } finally {
    pending.value = false
  }
}

async function changePassword() {
  if (pending.value) return
  pending.value = true
  securityError.value = ''
  try {
    await request('/api/profile/password', {
      method: 'POST',
      body: JSON.stringify({ currentPassword: currentPassword.value, newPassword: newPassword.value }),
    })
    user.value = null
    resetCsrf()
    notify('密码已修改，请用新密码登录')
    await router.replace('/login')
  } catch (e) {
    securityError.value = (e as Error).message
  } finally {
    pending.value = false
  }
}

const avatarDialog = ref<HTMLDialogElement>()
const input = ref<HTMLInputElement>()
const busy = ref(false)
const error = ref('')
const message = ref('')

async function saveAvatar(file?: File) {
  if (!user.value || busy.value) return
  if (file && (!['image/jpeg', 'image/png'].includes(file.type) || file.size > 20 * 1024 * 1024)) {
    message.value = ''
    error.value = '请选择不超过 20 MB 的 JPG 或 PNG 图片'
    return
  }
  busy.value = true
  error.value = ''
  message.value = ''
  const userId = user.value.id
  try {
    const data = new FormData()
    if (file) data.set('avatar', file)
    await request('/api/profile/avatar', file ? { method: 'POST', body: data } : { method: 'DELETE' })
    if (user.value?.id === userId) {
      user.value = { ...user.value, hasAvatar: Boolean(file) }
      avatarRevision.value++
    }
    message.value = file ? '头像已更新' : '已恢复默认头像'
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}

function fileSelected(event: Event) {
  const field = event.target as HTMLInputElement
  const file = field.files?.[0]
  field.value = ''
  if (file) void saveAvatar(file)
}
</script>

<template>
  <div v-if="user">
    <div class="page-heading"><h1>个人资料</h1></div>
    <section class="panel profile-card" :aria-busy="busy">
      <div class="profile-identity">
        <button type="button" class="avatar-preview-trigger" aria-label="查看头像" @click="avatarDialog?.showModal()">
          <UserAvatar :user="user" />
        </button>
        <div>
          <h2>{{ user.displayName }}</h2>
          <p>{{ user.role === 'ADMIN' ? '管理员' : '学生' }} · {{ user.username }}</p>
        </div>
      </div>
      <dialog ref="avatarDialog" class="avatar-dialog" aria-label="头像预览" @click.self="avatarDialog?.close()">
        <div class="avatar-dialog-header"><h2>头像预览</h2><button type="button" class="avatar-dialog-close" aria-label="关闭头像预览" @click="avatarDialog?.close()">×</button></div>
        <img v-if="user.hasAvatar" :src="`/api/profile/avatar?v=${avatarRevision}`" alt="当前头像" class="avatar-preview-image" />
        <div v-else class="avatar-preview-default"><UserAvatar :user="user" /><p>当前使用默认头像</p></div>
      </dialog>
      <div class="profile-controls">
        <input ref="input" type="file" aria-label="选择头像图片" accept="image/jpeg,image/png" hidden @change="fileSelected" />
        <button type="button" class="button secondary" @click="avatarDialog?.showModal()">查看头像</button>
        <button type="button" class="button primary" :disabled="busy" @click="input?.click()">
          <ImagePlus :size="17" />{{ busy ? '处理中…' : '上传头像' }}
        </button>
        <button v-if="user.hasAvatar" type="button" class="button secondary" :disabled="busy" @click="saveAvatar()">
          <Trash2 :size="16" />恢复默认头像
        </button>
      </div>
      <p class="profile-hint">JPG 或 PNG，最大 20 MB。图片尺寸不超过 8000 × 8000，且不超过 4000 万像素，上传后会裁成正方形。</p>
      <p v-if="error" role="alert" class="form-error">{{ error }}</p>
      <p v-if="message" role="status" class="profile-success">{{ message }}</p>
    </section>
    <section class="panel profile-card account-panel">
      <h2>信息维护</h2>
      <p v-if="profileError" class="form-error" role="alert">{{ profileError }}</p>
      <form v-if="ready" class="account-form" @submit.prevent="saveProfile">
        <label class="form-field">显示名称<input v-model="displayName" required maxlength="40" autocomplete="name" /></label>
        <label class="form-field">邮箱<input v-model="email" type="email" maxlength="254" autocomplete="email" /></label>
        <p class="profile-hint">
          {{
            recoveryReady
              ? '邮箱用于自助重置密码，请保持可用。'
              : '未绑定邮箱时无法自助重置密码，只能联系管理员。'
          }}
        </p>
        <div><button class="button primary" type="submit" :disabled="pending">保存个人资料</button></div>
      </form>
    </section>
    <section class="panel profile-card account-panel">
      <h2>账号安全</h2>
      <p v-if="securityError" class="form-error" role="alert">{{ securityError }}</p>
      <form class="account-form" @submit.prevent="changePassword">
        <h3>修改密码</h3>
        <label class="form-field">当前密码<input v-model="currentPassword" required type="password" maxlength="100" autocomplete="current-password" /></label>
        <label class="form-field">新密码<input v-model="newPassword" required type="password" minlength="8" maxlength="64" autocomplete="new-password" /></label>
        <div><button class="button primary" type="submit" :disabled="pending">修改密码</button></div>
      </form>
    </section>
  </div>
</template>

<style scoped>
.avatar-preview-trigger { padding: 0; border: 0; border-radius: 50%; background: transparent; cursor: pointer; }
.avatar-preview-trigger:focus-visible { outline: 2px solid #7e2130; outline-offset: 4px; }
.avatar-dialog { width: min(360px, calc(100vw - 40px)); border: 0; border-radius: 12px; padding: 20px; }
.avatar-dialog::backdrop { background: #0009; }
.avatar-dialog-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.avatar-dialog-header h2 { margin: 0; font-size: 18px; }
.avatar-dialog-close { border: 0; background: transparent; font-size: 28px; cursor: pointer; line-height: 1; }
.avatar-preview-image { display: block; width: 100%; aspect-ratio: 1; object-fit: contain; border-radius: 8px; }
.avatar-preview-default { display: grid; justify-items: center; gap: 12px; padding: 35px 0; }
.avatar-preview-default :deep(.campus-avatar) { width: 120px; height: 120px; }
.avatar-preview-default :deep(svg) { width: 60px; height: 60px; }
</style>
