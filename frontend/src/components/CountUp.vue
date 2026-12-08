<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    value: number
    duration?: number
    decimals?: number
    prefix?: string
    suffix?: string
  }>(),
  { duration: 900, decimals: 0, prefix: '', suffix: '' },
)

const shown = ref(0)
const reduced =
  typeof window !== 'undefined' &&
  window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
let frame = 0

function run(target: number) {
  cancelAnimationFrame(frame)
  if (reduced || props.duration <= 0) {
    shown.value = target
    return
  }
  const from = shown.value
  const started = performance.now()
  const step = (now: number) => {
    const progress = Math.min(1, (now - started) / props.duration)
    const eased = 1 - Math.pow(1 - progress, 3)
    shown.value = from + (target - from) * eased
    if (progress < 1) frame = requestAnimationFrame(step)
    else shown.value = target
  }
  frame = requestAnimationFrame(step)
}

watch(() => props.value, run, { immediate: true })
onUnmounted(() => cancelAnimationFrame(frame))

const text = computed(() =>
  Number.isFinite(shown.value) ? shown.value.toFixed(props.decimals) : (0).toFixed(props.decimals),
)
</script>

<template>
  <span class="count-up" :aria-label="`${prefix}${value}${suffix}`">{{ prefix }}{{ text }}{{ suffix }}</span>
</template>

<style scoped>
.count-up {
  font-variant-numeric: tabular-nums;
}
</style>
