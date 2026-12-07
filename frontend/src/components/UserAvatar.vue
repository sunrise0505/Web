<script setup lang="ts">
import { ref, watch } from 'vue'
import { ShieldCheck, UserRound } from 'lucide-vue-next'
import { avatarRevision } from '../state'
import type { User } from '../types'

const props = defineProps<{ user: User }>()
const failed = ref(false)
watch(() => [props.user.id, props.user.hasAvatar, avatarRevision.value], () => { failed.value = false })
</script>

<template>
  <span class="campus-avatar" aria-hidden="true">
    <img
      v-if="user.hasAvatar && !failed"
      :src="`/api/profile/avatar?v=${avatarRevision}`"
      alt=""
      @error="failed = true"
    />
    <ShieldCheck v-else-if="user.role === 'ADMIN'" :size="19" />
    <UserRound v-else :size="19" />
  </span>
</template>
