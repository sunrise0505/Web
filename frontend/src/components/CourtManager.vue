<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { X } from 'lucide-vue-next'
import type { Court, Venue } from '../types'
import { request } from '../api'
import { notify } from '../state'

const props = defineProps<{ venue: Venue }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLDialogElement>()
const courts = ref<Court[]>([])
const name = ref('')
const busy = ref(false)
const loading = ref(true)
const error = ref('')
const path = `/api/admin/venues/${props.venue.id}/courts`

async function load() {
  loading.value = true
  error.value = ''
  try {
    courts.value = await request<Court[]>(`/api/venues/${props.venue.id}/courts`)
  } catch (e) {
    error.value = (e as Error).message
  } finally { loading.value = false }
}

async function save(court?: Court) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await request<Court>(court ? `${path}/${court.id}` : path, {
      method: court ? 'PUT' : 'POST',
      body: JSON.stringify(court ? { enabled: !court.enabled } : { name: name.value.trim() }),
    })
    name.value = ''
    await load()
    notify(court ? '场地状态已更新' : '场地已添加')
  } catch (e) {
    error.value = (e as Error).message
  } finally { busy.value = false }
}

onMounted(() => {
  dialog.value?.showModal()
  void load()
})
</script>

<template>
  <dialog ref="dialog" class="venue-dialog" @close="emit('close')" @cancel.prevent="busy || dialog?.close()">
    <div class="modal-header">
      <h2>场地管理</h2>
      <button type="button" class="icon-button" aria-label="关闭场地管理" :disabled="busy" @click="dialog?.close()"><X :size="19" /></button>
    </div>
    <p class="muted">{{ venue.name }} · {{ venue.campus }}</p>
    <p v-if="loading" role="status">正在读取场地…</p>
    <p v-else-if="!courts.length" class="muted">添加场地时会为旧预约建立默认场地。</p>
    <ul v-else class="booking-event-list">
      <li v-for="court in courts" :key="court.id">
        <strong>{{ court.name }}</strong>
        <span>{{ court.enabled ? '开放预约' : '暂停预约' }}</span>
        <button type="button" class="button secondary" :disabled="busy" @click="save(court)">{{ court.enabled ? '暂停' : '启用' }}</button>
      </li>
    </ul>
    <form @submit.prevent="save()">
      <label class="form-field">场地名称<input v-model="name" required maxlength="40" placeholder="例如 2 号场" :disabled="busy" /></label>
      <p v-if="error" class="form-error" role="alert">{{ error }}</p>
      <div class="modal-footer">
        <button type="button" class="button secondary" :disabled="busy || loading" @click="load">刷新</button>
        <button class="button primary" :disabled="busy || loading || !name.trim()">添加场地</button>
      </div>
    </form>
  </dialog>
</template>
