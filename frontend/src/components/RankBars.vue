<script setup lang="ts">
import { computed } from 'vue'

export interface RankItem {
  label: string
  value: number
  /** 相对最高值的百分比（0~100），由调用方计算 */
  ratio: number
  sub?: string
  color?: string
}

const props = withDefaults(
  defineProps<{
    items: RankItem[]
    unit?: string
    color?: string
    showRank?: boolean
  }>(),
  { unit: '', color: '#16724e', showRank: true },
)

const bars = computed(() => props.items.map((item, index) => ({ ...item, index })))
</script>

<template>
  <ol class="rank-bars">
    <li v-for="bar in bars" :key="bar.index" :style="{ '--i': bar.index }">
      <div class="rank-head">
        <span v-if="showRank" class="rank-no" :class="{ top: bar.index < 3 }">{{ bar.index + 1 }}</span>
        <span class="rank-label" :title="bar.label">{{ bar.label }}</span>
        <span v-if="bar.sub" class="rank-sub">{{ bar.sub }}</span>
        <span class="rank-value">{{ bar.value }}{{ unit }}</span>
      </div>
      <div class="rank-track" aria-hidden="true">
        <i
          :style="{
            width: `${Math.max(bar.value > 0 ? 2 : 0, Math.min(100, bar.ratio))}%`,
            background: bar.color ?? color,
          }"
        ></i>
      </div>
    </li>
  </ol>
</template>

<style scoped>
.rank-bars {
  display: grid;
  gap: 11px;
  margin: 0;
  padding: 0;
  list-style: none;
  counter-reset: rank;
}
.rank-bars li {
  animation: fade-up var(--dur-base) var(--ease-out) both;
  animation-delay: calc(var(--i, 0) * 45ms);
}
.rank-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 5px;
  font-size: 13px;
}
.rank-no {
  flex: none;
  width: 18px;
  height: 18px;
  display: grid;
  place-items: center;
  border-radius: var(--r-xs);
  background: var(--line);
  color: var(--muted);
  font-size: 11px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.rank-no.top {
  background: var(--green-soft);
  color: var(--green-strong);
}
.rank-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}
.rank-sub {
  flex: none;
  color: var(--muted);
  font-size: 12px;
}
.rank-value {
  margin-inline-start: auto;
  flex: none;
  color: var(--ink-2);
  font-variant-numeric: tabular-nums;
}
.rank-track {
  height: 7px;
  border-radius: var(--r-pill);
  background: var(--line);
  overflow: hidden;
}
.rank-track i {
  display: block;
  height: 100%;
  border-radius: inherit;
  transform-origin: left center;
  animation: grow-x var(--dur-slow) var(--ease-out) both;
  animation-delay: calc(var(--i, 0) * 45ms + 120ms);
}
</style>
