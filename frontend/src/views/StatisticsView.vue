<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { RefreshCw } from 'lucide-vue-next'
import { request } from '../api'
import type { Statistics } from '../types'

const days = ref<7 | 30>(7)
const data = ref<Statistics>()
const error = ref('')
const busy = ref(false)
let active: AbortController | undefined

const total = computed(() => data.value?.daily.reduce((sum, day) => sum + day.count, 0) ?? 0)
const venueCount = computed(() => data.value?.campuses.reduce((sum, campus) => sum + campus.venueCount, 0) ?? 0)
const openCount = computed(() => data.value?.campuses.reduce((sum, campus) => sum + campus.openCount, 0) ?? 0)
const maxDay = computed(() => Math.max(1, ...(data.value?.daily.map(day => day.count) ?? [])))
const maxCampus = computed(() => Math.max(1, ...(data.value?.campuses.map(campus => campus.venueCount) ?? [])))

async function load() {
  active?.abort()
  const pending = new AbortController()
  active = pending
  busy.value = true
  error.value = ''
  try {
    const result = await request<Statistics>(`/api/statistics?days=${days.value}`, { signal: pending.signal })
    if (active === pending) data.value = result
  } catch (e) {
    if (!pending.signal.aborted) error.value = (e as Error).message
  } finally {
    if (active === pending) busy.value = false
  }
}

function changeRange(range: 7 | 30) {
  if (range === days.value) return
  days.value = range
  data.value = undefined
  void load()
}

onMounted(load)
onUnmounted(() => active?.abort())
</script>

<template>
  <div class="page-heading statistics-heading">
    <div><h1>数据统计</h1><p>按预约使用日期汇总，包含各审核状态的预约。</p></div>
    <div class="statistics-controls">
      <div class="statistics-range" role="group" aria-label="统计时间范围">
        <button type="button" :aria-pressed="days === 7" @click="changeRange(7)">近 7 天</button>
        <button type="button" :aria-pressed="days === 30" @click="changeRange(30)">近 30 天</button>
      </div>
      <button type="button" class="button secondary" :disabled="busy" @click="load"><RefreshCw :size="16" />刷新</button>
    </div>
  </div>
  <p v-if="error" class="form-error" role="alert">{{ error }}</p>
  <p v-if="busy && !data" role="status">正在加载统计数据…</p>
  <div v-if="data" :aria-busy="busy">
    <dl class="statistics-summary">
      <div class="panel"><dt>区间预约量</dt><dd>{{ total }} <small>笔</small></dd></div>
      <div class="panel"><dt>覆盖校区</dt><dd>{{ data.campuses.length }} <small>个</small></dd></div>
      <div class="panel"><dt>开放预约场馆</dt><dd>{{ openCount }} <small>/ {{ venueCount }}</small></dd></div>
    </dl>
    <div class="statistics-grid">
      <section class="panel statistics-panel" aria-labelledby="daily-title">
        <div class="chart-heading">
          <h2 id="daily-title">预约趋势</h2>
          <p>{{ data.startDate }} 至 {{ data.endDate }}</p>
        </div>
        <ol class="trend-chart" :style="{ '--chart-days': data.daily.length }">
          <li v-for="(day, index) in data.daily" :key="day.date" :aria-label="`${day.date}，${day.count} 笔`" :title="`${day.date} · ${day.count} 笔`">
            <div class="trend-column" aria-hidden="true">
              <span v-if="day.count && data.daily.length === 7" class="trend-value">{{ day.count }}</span>
              <i :style="{ height: `${(day.count / maxDay) * 100}%` }"></i>
            </div>
            <span aria-hidden="true" class="trend-label">{{ data.daily.length === 7 || (index % 7 === 0 && index < data.daily.length - 3) || index === data.daily.length - 1 ? day.date.slice(5).replace('-', '/') : '' }}</span>
          </li>
        </ol>
        <p v-if="total === 0" class="chart-note">所选日期内暂无预约。</p>
      </section>
      <section class="panel statistics-panel" aria-labelledby="campus-chart-title">
        <div class="chart-heading">
          <h2 id="campus-chart-title">各校区场馆</h2>
          <p>开放数 / 总数 · 同期预约量</p>
        </div>
        <ul v-if="data.campuses.length" class="campus-bar-list">
          <li v-for="campus in data.campuses" :key="campus.name">
            <div class="campus-bar-label"><strong>{{ campus.name }}</strong><span>{{ campus.openCount }} / {{ campus.venueCount }} · {{ campus.bookingCount }} 笔</span></div>
            <div class="campus-bar-track" aria-hidden="true">
              <span :style="{ width: `${(campus.venueCount / maxCampus) * 100}%` }">
                <i :style="{ width: `${(campus.openCount / Math.max(campus.venueCount, 1)) * 100}%` }"></i>
              </span>
            </div>
          </li>
        </ul>
        <p v-else class="chart-note">暂无场馆记录。</p>
      </section>
    </div>
  </div>
</template>
