<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'

export interface LinePoint {
  label: string
  value: number
  note?: string
}

const props = withDefaults(
  defineProps<{
    points: LinePoint[]
    height?: number
    unit?: string
    color?: string
    area?: boolean
    /** 折线生长动画时长（毫秒），0 表示不做动画 */
    duration?: number
  }>(),
  { height: 210, unit: '', color: '#16724e', area: true, duration: 900 },
)

const wrap = ref<HTMLElement>()
const width = ref(560)
const hover = ref<number | null>(null)
const replay = ref(0)
let observer: ResizeObserver | undefined

const pad = { top: 14, right: 12, bottom: 24, left: 38 }
const inner = computed(() => ({
  w: Math.max(80, width.value - pad.left - pad.right),
  h: Math.max(40, props.height - pad.top - pad.bottom),
}))

/** 取整到「好看」的刻度上限，避免出现 3.7 这种坐标轴。 */
const yMax = computed(() => {
  const max = Math.max(0, ...props.points.map(point => point.value))
  if (max === 0) return 4
  const magnitude = Math.pow(10, Math.floor(Math.log10(max)))
  const normalised = max / magnitude
  const step = normalised <= 1 ? 1 : normalised <= 2 ? 2 : normalised <= 5 ? 5 : 10
  return step * magnitude
})

const ticks = computed(() => {
  const steps = 4
  return Array.from({ length: steps + 1 }, (_, index) => (yMax.value / steps) * index)
})

const coords = computed(() =>
  props.points.map((point, index) => {
    const ratio = props.points.length > 1 ? index / (props.points.length - 1) : 0.5
    return {
      x: pad.left + ratio * inner.value.w,
      y: pad.top + inner.value.h - (point.value / yMax.value) * inner.value.h,
      ...point,
    }
  }),
)

const linePath = computed(() => {
  if (!coords.value.length) return ''
  return coords.value
    .map((point, index) => `${index === 0 ? 'M' : 'L'}${point.x.toFixed(1)},${point.y.toFixed(1)}`)
    .join(' ')
})

const areaPath = computed(() => {
  if (!coords.value.length) return ''
  const first = coords.value[0]
  const last = coords.value[coords.value.length - 1]
  const base = pad.top + inner.value.h
  return `${linePath.value} L${last.x.toFixed(1)},${base} L${first.x.toFixed(1)},${base} Z`
})

/** 横轴标签抽稀：最多显示 8 个，避免文字重叠。 */
const labelStep = computed(() => Math.max(1, Math.ceil(props.points.length / 8)))
const showDot = computed(() => props.points.length <= 14)

const active = computed(() => (hover.value === null ? null : (coords.value[hover.value] ?? null)))
const summary = computed(() => {
  const values = props.points.map(point => point.value)
  const total = values.reduce((sum, value) => sum + value, 0)
  return `折线图，共 ${values.length} 个数据点，合计 ${total}${props.unit}，最高 ${Math.max(0, ...values)}${props.unit}`
})

function move(event: MouseEvent) {
  const box = wrap.value?.getBoundingClientRect()
  if (!box || !coords.value.length) return
  const x = event.clientX - box.left
  let nearest = 0
  let distance = Infinity
  coords.value.forEach((point, index) => {
    const gap = Math.abs(point.x - x)
    if (gap < distance) {
      distance = gap
      nearest = index
    }
  })
  hover.value = nearest
}

function tooltipStyle(point: { x: number; y: number }) {
  const ratio = width.value ? point.x / width.value : 0
  return {
    left: `${point.x}px`,
    top: `${point.y}px`,
    transform: `translate(${ratio > 0.75 ? '-100%' : ratio < 0.25 ? '0' : '-50%'}, -120%)`,
  }
}

watch(
  () => props.points,
  () => {
    replay.value += 1
    hover.value = null
  },
)

onMounted(() => {
  if (!wrap.value) return
  width.value = wrap.value.clientWidth || 560
  observer = new ResizeObserver(entries => {
    const entry = entries[0]
    if (entry) width.value = Math.max(240, entry.contentRect.width)
  })
  observer.observe(wrap.value)
})
onUnmounted(() => observer?.disconnect())
</script>

<template>
  <div ref="wrap" class="line-chart" @mouseleave="hover = null">
    <svg :width="width" :height="height" :viewBox="`0 0 ${width} ${height}`" role="img" :aria-label="summary">
      <defs>
        <linearGradient :id="`line-area-${replay}`" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" :stop-color="color" stop-opacity="0.24" />
          <stop offset="100%" :stop-color="color" stop-opacity="0" />
        </linearGradient>
      </defs>

      <g class="grid">
        <template v-for="(tick, index) in ticks" :key="index">
          <line
            :x1="pad.left"
            :x2="width - pad.right"
            :y1="pad.top + inner.h - (tick / yMax) * inner.h"
            :y2="pad.top + inner.h - (tick / yMax) * inner.h"
          />
          <text
            :x="pad.left - 8"
            :y="pad.top + inner.h - (tick / yMax) * inner.h + 4"
            text-anchor="end"
          >{{ Number.isInteger(tick) ? tick : tick.toFixed(1) }}</text>
        </template>
      </g>

      <g :key="`series-${replay}`" class="series">
        <path v-if="area && areaPath" class="area" :d="areaPath" :fill="`url(#line-area-${replay})`" />
        <path
          v-if="linePath"
          class="line"
          :d="linePath"
          fill="none"
          :stroke="color"
          pathLength="1"
          :style="{ animationDuration: `${duration}ms` }"
        />
        <template v-if="showDot">
          <circle
            v-for="(point, index) in coords"
            :key="index"
            class="dot"
            :class="{ on: hover === index }"
            :cx="point.x"
            :cy="point.y"
            :r="hover === index ? 5 : 3"
            :fill="color"
            :style="{ animationDelay: `${duration * 0.6 + index * 22}ms` }"
          />
        </template>
      </g>

      <g class="axis">
        <text
          v-for="(point, index) in coords"
          :key="`label-${index}`"
          v-show="index % labelStep === 0 || index === coords.length - 1"
          :x="point.x"
          :y="height - 6"
          text-anchor="middle"
        >{{ point.label }}</text>
      </g>

      <line
        v-if="active"
        class="cursor"
        :x1="active.x"
        :x2="active.x"
        :y1="pad.top"
        :y2="pad.top + inner.h"
      />
      <rect
        class="hit"
        :x="pad.left"
        :y="pad.top"
        :width="inner.w"
        :height="inner.h"
        fill="transparent"
        @mousemove="move"
      />
    </svg>

    <div v-if="active" class="tip" :style="tooltipStyle(active)">
      <strong>{{ active.value }}{{ unit }}</strong>
      <span>{{ active.note ?? active.label }}</span>
    </div>
  </div>
</template>

<style scoped>
.line-chart {
  position: relative;
  width: 100%;
}
.line-chart svg {
  display: block;
  overflow: visible;
}
.grid line {
  stroke: var(--line);
  stroke-width: 1;
}
.grid text,
.axis text {
  fill: var(--muted);
  font-size: 11px;
}
.line {
  stroke-width: 2.4;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-dasharray: 1;
  stroke-dashoffset: 1;
  animation: draw-stroke var(--dur-slower) var(--ease-out) both;
}
.area {
  animation: fade-in var(--dur-slower) ease-out both;
  animation-delay: 260ms;
}
.dot {
  opacity: 0;
  animation: scale-in var(--dur-fast) var(--ease-spring) both;
  transition: r var(--dur-fast) ease;
}
.dot.on {
  stroke: #fff;
  stroke-width: 2;
}
.cursor {
  stroke: var(--line-strong);
  stroke-width: 1;
  stroke-dasharray: 3 3;
}
.hit {
  cursor: crosshair;
}
.tip {
  position: absolute;
  display: grid;
  gap: 2px;
  padding: 6px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--surface);
  box-shadow: var(--shadow-md);
  font-size: 12px;
  white-space: nowrap;
  pointer-events: none;
  animation: fade-in var(--dur-fast) ease-out both;
}
.tip span {
  color: var(--muted);
}
</style>
