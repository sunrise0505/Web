<script setup lang="ts">
import { computed, ref } from 'vue'

export interface DonutItem {
  label: string
  value: number
  color: string
}

const props = withDefaults(
  defineProps<{
    items: DonutItem[]
    size?: number
    thickness?: number
    unit?: string
    centerLabel?: string
  }>(),
  { size: 172, thickness: 24, unit: '', centerLabel: '合计' },
)

const active = ref<number | null>(null)
const radius = computed(() => (props.size - props.thickness) / 2)
const total = computed(() => props.items.reduce((sum, item) => sum + item.value, 0))

/** 每段的起始位置（0~1）与长度（0~1），用于 stroke-dasharray 绘制。 */
const segments = computed(() => {
  let cursor = 0
  return props.items.map((item, index) => {
    const length = total.value === 0 ? 0 : item.value / total.value
    const segment = { ...item, index, start: cursor, length, share: length * 100 }
    cursor += length
    return segment
  })
})

const empty = computed(() => total.value === 0)
</script>

<template>
  <div class="donut" :class="{ empty }">
    <div class="donut-ring" :style="{ width: `${size}px`, height: `${size}px` }">
      <svg :width="size" :height="size" :viewBox="`0 0 ${size} ${size}`" role="img"
           :aria-label="`环形图，共 ${items.length} 类，合计 ${total}${unit}`">
        <circle
          class="track"
          :cx="size / 2"
          :cy="size / 2"
          :r="radius"
          fill="none"
          :stroke-width="thickness"
        />
        <g transform="rotate(-90)" :transform-origin="`${size / 2} ${size / 2}`">
          <circle
            v-for="segment in segments"
            :key="segment.index"
            class="seg"
            :class="{ dim: active !== null && active !== segment.index }"
            :cx="size / 2"
            :cy="size / 2"
            :r="radius"
            fill="none"
            :stroke="segment.color"
            :stroke-width="active === segment.index ? thickness + 4 : thickness"
            pathLength="1"
            :style="{
              '--len': segment.length,
              '--start': segment.start,
              animationDelay: `${segment.index * 70}ms`,
            }"
            @mouseenter="active = segment.index"
            @mouseleave="active = null"
          />
        </g>
      </svg>
      <div class="donut-center">
        <strong>{{ active === null ? total : segments[active]?.value }}</strong>
        <span>{{ active === null ? centerLabel : segments[active]?.label }}</span>
      </div>
    </div>

    <ul class="donut-legend">
      <li
        v-for="segment in segments"
        :key="segment.index"
        :class="{ on: active === segment.index }"
        @mouseenter="active = segment.index"
        @mouseleave="active = null"
      >
        <i :style="{ background: segment.color }" aria-hidden="true"></i>
        <span class="donut-label">{{ segment.label }}</span>
        <span class="donut-value">{{ segment.value }}{{ unit }}</span>
        <span class="donut-share">{{ segment.share.toFixed(1) }}%</span>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.donut {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: clamp(16px, 3vw, 30px);
}
.donut-ring {
  position: relative;
  flex: none;
  margin-inline: auto;
  animation: chart-reveal var(--dur-slow) var(--ease-out) both;
}
.donut-ring svg {
  display: block;
  overflow: visible;
}
.track {
  stroke: var(--line);
}
.seg {
  stroke-dasharray: var(--len) 1;
  stroke-dashoffset: calc(var(--start) * -1);
  animation: donut-grow var(--dur-slower) var(--ease-out) both;
  transition:
    stroke-width var(--dur-fast) ease,
    opacity var(--dur-fast) ease;
  cursor: pointer;
}
.seg.dim {
  opacity: 0.35;
}
@keyframes donut-grow {
  from {
    stroke-dasharray: 0 1;
  }
}
.donut-center {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  gap: 2px;
  text-align: center;
  pointer-events: none;
}
.donut-center strong {
  font-size: 26px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.donut-center span {
  color: var(--muted);
  font-size: 12px;
}
.donut-legend {
  flex: 1 1 190px;
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.donut-legend li {
  display: grid;
  grid-template-columns: 10px 1fr auto auto;
  align-items: center;
  gap: 9px;
  padding: 5px 8px;
  border-radius: var(--r-xs);
  font-size: 13px;
  transition: background var(--dur-fast) ease;
}
.donut-legend li.on {
  background: var(--green-faint);
}
.donut-legend i {
  width: 10px;
  height: 10px;
  border-radius: 3px;
}
.donut-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.donut-value,
.donut-share {
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.donut-share {
  min-width: 46px;
  text-align: right;
}
.empty .donut-ring {
  opacity: 0.6;
}
</style>
