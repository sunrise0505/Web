<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { RefreshCw } from 'lucide-vue-next'
import { request } from '../api'
import { user } from '../state'
import { statusLabels } from '../types'
import { loanStatusLabels, repairStatusLabels } from '../campus-services'
import type { LoanStatus, RepairStatus } from '../campus-services'
import type { BookingStatus, Monitor, Statistics } from '../types'
import CountUp from '../components/CountUp.vue'
import DonutChart from '../components/DonutChart.vue'
import LineChart from '../components/LineChart.vue'
import RankBars from '../components/RankBars.vue'
import SkeletonBlock from '../components/SkeletonBlock.vue'
import { bookingStatusColors, colorAt, loanStatusColors, repairStatusColors } from '../palette'

const admin = computed(() => user.value?.role === 'ADMIN')
const days = ref<7 | 30>(7)
const data = ref<Statistics>()
const monitor = ref<Monitor>()
const error = ref('')
const monitorError = ref('')
const busy = ref(false)
const autoRefresh = ref(true)
let active: AbortController | undefined
let timer: ReturnType<typeof setInterval> | undefined

/* ---------------- 预约统计派生数据 ---------------- */
const total = computed(() => data.value?.daily.reduce((sum, day) => sum + day.count, 0) ?? 0)
const venueCount = computed(() => data.value?.campuses.reduce((sum, campus) => sum + campus.venueCount, 0) ?? 0)
const openCount = computed(() => data.value?.campuses.reduce((sum, campus) => sum + campus.openCount, 0) ?? 0)

const trendPoints = computed(() =>
  (data.value?.daily ?? []).map(day => ({
    label: day.date.slice(5).replace('-', '/'),
    value: day.count,
    note: `${day.date} · ${day.count} 笔`,
  })),
)

const statusItems = computed(() =>
  (data.value?.statuses ?? [])
    .filter(item => item.count > 0)
    .map(item => ({
      label: statusLabels[item.status as BookingStatus] ?? item.status,
      value: item.count,
      color: bookingStatusColors[item.status] ?? colorAt(0),
    })),
)

const categoryItems = computed(() =>
  (data.value?.categories ?? []).map((item, index) => ({
    label: item.name,
    value: item.count,
    color: colorAt(index),
  })),
)

const rankingItems = computed(() =>
  (data.value?.venueRanking ?? []).map(item => ({
    label: item.name,
    sub: `${item.campus} · ${item.category}`,
    value: item.count,
    ratio: item.ratio,
  })),
)

const maxCampusBooking = computed(() =>
  Math.max(1, ...(data.value?.campuses.map(campus => campus.bookingCount) ?? [])),
)
const campusItems = computed(() =>
  (data.value?.campuses ?? []).map(item => ({
    label: item.name,
    sub: `${item.openCount} / ${item.venueCount} 开放`,
    value: item.bookingCount,
    ratio: (item.bookingCount / maxCampusBooking.value) * 100,
  })),
)

const rateMeters = computed(() => {
  const rates = data.value?.rates
  if (!rates) return []
  return [
    { label: '审核通过率', value: rates.approvalRate, hint: '已通过 + 已签到 + 未签到 占已审核申请', tone: 'good' },
    { label: '签到率', value: rates.checkInRate, hint: '已签到占已结束的通过预约', tone: 'good' },
    { label: '爽约率', value: rates.noShowRate, hint: '通过后未签到占已结束的通过预约', tone: 'bad' },
    { label: '取消率', value: rates.cancelRate, hint: '已取消占区间全部预约', tone: 'bad' },
    { label: '过期率', value: rates.expireRate, hint: '到点未审核占全部待审核申请', tone: 'bad' },
  ]
})

/* ---------------- 校园服务派生数据 ---------------- */
const repairItems = computed(() =>
  Object.entries(data.value?.repairs.byStatus ?? {})
    .filter(([, count]) => count > 0)
    .map(([status, count]) => ({
      label: repairStatusLabels[status as RepairStatus] ?? status,
      value: count,
      color: repairStatusColors[status] ?? colorAt(0),
    })),
)
const repairCategoryItems = computed(() =>
  (data.value?.repairs.categories ?? []).slice(0, 5).map((item, index) => ({
    label: item.name,
    value: item.count,
    ratio: item.share,
    color: colorAt(index + 3),
  })),
)
const loanItems = computed(() =>
  Object.entries(data.value?.loans.byStatus ?? {})
    .filter(([, count]) => count > 0)
    .map(([status, count]) => ({
      label: loanStatusLabels[status as LoanStatus] ?? status,
      value: count,
      color: loanStatusColors[status] ?? colorAt(0),
    })),
)

const ratingItems = computed(() =>
  (data.value?.reviews.venueRatings ?? []).map(item => ({
    label: item.name,
    sub: `${item.campus} · ${item.count} 条评价`,
    value: item.averageRating,
    ratio: item.averageRating / 5 * 100,
  })),
)

/* ---------------- 系统监控派生数据 ---------------- */
const requestPoints = computed(() =>
  (monitor.value?.traffic.hourly ?? []).map(hour => ({
    label: hour.label,
    value: hour.requests,
    note: `${hour.label} · 错误 ${hour.errors} · 慢请求 ${hour.slow}`,
  })),
)
const latencyPoints = computed(() =>
  (monitor.value?.traffic.hourly ?? []).map(hour => ({
    label: hour.label,
    value: hour.avgMs,
    note: `${hour.label} · 平均 ${hour.avgMs} ms`,
  })),
)

const uptime = computed(() => {
  const seconds = monitor.value?.system.uptimeSeconds ?? 0
  const days = Math.floor(seconds / 86400)
  const hours = Math.floor((seconds % 86400) / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  if (days) return `${days} 天 ${hours} 小时`
  if (hours) return `${hours} 小时 ${minutes} 分`
  return `${minutes} 分钟`
})

const healthState = computed(() => {
  const system = monitor.value?.system
  if (!system) return 'idle'
  if (!system.dbHealthy) return 'danger'
  if (system.heapPercent >= 85 || (monitor.value?.traffic.errorRate24h ?? 0) >= 5) return 'warn'
  return 'ok'
})
const healthText = computed(() => {
  if (!monitor.value) return '未获取'
  if (healthState.value === 'danger') return '数据库连接异常'
  if (healthState.value === 'warn') return '资源或错误率偏高'
  return '运行正常'
})

const meterClass = (value: number, warn = 75, danger = 90) =>
  value >= danger ? 'danger' : value >= warn ? 'warn' : ''

/* ---------------- 数据加载 ---------------- */
async function load() {
  active?.abort()
  const pending = new AbortController()
  active = pending
  busy.value = true
  error.value = ''
  try {
    const tasks: Promise<unknown>[] = [
      request<Statistics>(`/api/statistics?days=${days.value}`, { signal: pending.signal }).then(result => {
        if (active === pending) data.value = result
      }),
    ]
    if (admin.value) {
      tasks.push(
        request<Monitor>('/api/admin/monitor', { signal: pending.signal })
          .then(result => {
            if (active === pending) {
              monitor.value = result
              monitorError.value = ''
            }
          })
          .catch((e: Error) => {
            if (!pending.signal.aborted) monitorError.value = e.message
          }),
      )
    }
    await Promise.all(tasks)
  } catch (e) {
    if (!pending.signal.aborted) error.value = (e as Error).message
  } finally {
    if (active === pending) busy.value = false
  }
}

async function loadMonitor() {
  if (!admin.value) return
  try {
    monitor.value = await request<Monitor>('/api/admin/monitor')
    monitorError.value = ''
  } catch (e) {
    monitorError.value = (e as Error).message
  }
}

function changeRange(range: 7 | 30) {
  if (range === days.value) return
  days.value = range
  data.value = undefined
  void load()
}

function toggleAuto() {
  autoRefresh.value = !autoRefresh.value
}

onMounted(() => {
  void load()
  timer = setInterval(() => {
    if (autoRefresh.value && !document.hidden) void loadMonitor()
  }, 30_000)
})
onUnmounted(() => {
  active?.abort()
  if (timer) clearInterval(timer)
})
</script>

<template>
  <div class="page-heading statistics-heading">
    <div>
      <h1>数据统计</h1>
      <p>预约使用日期汇总、校园服务运行情况与系统监控指标。</p>
    </div>
    <div class="statistics-controls">
      <div class="statistics-range" role="group" aria-label="统计时间范围">
        <button type="button" :aria-pressed="days === 7" @click="changeRange(7)">近 7 天</button>
        <button type="button" :aria-pressed="days === 30" @click="changeRange(30)">近 30 天</button>
      </div>
      <button type="button" class="button secondary" :disabled="busy" @click="load">
        <RefreshCw :size="16" :class="{ 'spin-once': busy }" />刷新
      </button>
    </div>
  </div>

  <p v-if="error" class="form-error" role="alert">{{ error }}</p>

  <!-- ============ 系统监控（管理员） ============ -->
  <section v-if="admin" class="stats-section" aria-labelledby="monitor-title">
    <div class="section-head">
      <h2 id="monitor-title">系统监控</h2>
      <div class="monitor-meta">
        <span class="health">
          <i class="status-dot" :class="{ warn: healthState === 'warn', danger: healthState === 'danger', idle: healthState === 'idle' }"></i>
          {{ healthText }}
        </span>
        <button type="button" class="plain-action" :aria-pressed="autoRefresh" @click="toggleAuto">
          {{ autoRefresh ? '自动刷新已开启（30 秒）' : '自动刷新已关闭' }}
        </button>
      </div>
    </div>

    <p v-if="monitorError" class="form-error" role="status">监控数据获取失败：{{ monitorError }}</p>

    <div v-if="monitor" class="metric-grid stagger">
      <article class="panel metric-card" style="--i: 0">
        <span class="metric-label">在线用户</span>
        <strong class="metric-value"><CountUp :value="monitor.traffic.onlineUsers" /><small>人</small></strong>
        <span class="metric-sub">活跃会话 {{ monitor.traffic.activeSessions }} 个</span>
      </article>
      <article class="panel metric-card" style="--i: 1">
        <span class="metric-label">24 小时请求量</span>
        <strong class="metric-value"><CountUp :value="monitor.traffic.requests24h" /><small>次</small></strong>
        <span class="metric-sub">累计 {{ monitor.traffic.totalRequests }} 次</span>
      </article>
      <article class="panel metric-card" style="--i: 2">
        <span class="metric-label">平均响应耗时</span>
        <strong class="metric-value"><CountUp :value="monitor.traffic.avgMs24h" :decimals="1" /><small>ms</small></strong>
        <span class="metric-sub">慢请求 {{ monitor.traffic.slow24h }} 次</span>
      </article>
      <article class="panel metric-card" style="--i: 3">
        <span class="metric-label">接口错误率</span>
        <strong class="metric-value"><CountUp :value="monitor.traffic.errorRate24h" :decimals="1" /><small>%</small></strong>
        <span class="metric-sub">24 小时错误 {{ monitor.traffic.errors24h }} 次</span>
      </article>
      <article class="panel metric-card" style="--i: 4">
        <span class="metric-label">JVM 堆内存</span>
        <strong class="metric-value"><CountUp :value="monitor.system.heapPercent" /><small>%</small></strong>
        <span class="meter" :class="meterClass(monitor.system.heapPercent, 75, 90)" aria-hidden="true">
          <i :style="{ width: `${monitor.system.heapPercent}%` }"></i>
        </span>
        <span class="metric-sub">{{ monitor.system.heapUsedMb }} / {{ monitor.system.heapMaxMb }} MB · {{ monitor.system.threads }} 线程</span>
      </article>
      <article class="panel metric-card" style="--i: 5">
        <span class="metric-label">数据库</span>
        <strong class="metric-value"><CountUp :value="monitor.system.dbPingMs" :decimals="1" /><small>ms</small></strong>
        <span class="metric-sub">
          {{ monitor.system.dbHealthy ? '连接正常' : '连接异常' }} · 连接池 {{ monitor.system.poolActive }} 忙 /
          {{ monitor.system.poolIdle }} 闲
        </span>
      </article>
      <article class="panel metric-card" style="--i: 6">
        <span class="metric-label">运行时长</span>
        <strong class="metric-value metric-text">{{ uptime }}</strong>
        <span class="metric-sub">JDK {{ monitor.system.javaVersion }} · {{ monitor.system.profile }} 模式</span>
      </article>
      <article class="panel metric-card" style="--i: 7">
        <span class="metric-label">今日场地占用率</span>
        <strong class="metric-value"><CountUp :value="monitor.today.occupancyRate" :decimals="1" /><small>%</small></strong>
        <span class="meter" :class="meterClass(monitor.today.occupancyRate, 80, 95)" aria-hidden="true">
          <i :style="{ width: `${monitor.today.occupancyRate}%` }"></i>
        </span>
        <span class="metric-sub">已占用 {{ monitor.today.occupiedSlots }} / 可预约 {{ monitor.today.openSlots }} 个时段</span>
      </article>
    </div>

    <div v-if="monitor" class="statistics-grid monitor-charts">
      <section class="panel statistics-panel">
        <div class="chart-heading">
          <h3>接口访问量（近 24 小时）</h3>
          <p>按整点小时聚合的业务接口请求数</p>
        </div>
        <LineChart :points="requestPoints" unit=" 次" color="#16724e" />
      </section>
      <section class="panel statistics-panel">
        <div class="chart-heading">
          <h3>平均响应耗时（近 24 小时）</h3>
          <p>超过 500 ms 计入慢请求</p>
        </div>
        <LineChart :points="latencyPoints" unit=" ms" color="#5b7fa6" :area="false" />
      </section>
    </div>
  </section>

  <!-- ============ 预约统计 ============ -->
  <section class="stats-section" aria-labelledby="booking-stats-title">
    <div class="section-head">
      <h2 id="booking-stats-title">预约统计</h2>
      <p v-if="data" class="chart-note">{{ data.startDate }} 至 {{ data.endDate }}</p>
    </div>

    <SkeletonBlock v-if="!data" :rows="4" chart label="正在加载统计数据…" />

    <template v-else>
      <dl class="statistics-summary stagger">
        <div class="panel" style="--i: 0">
          <dt>区间预约量</dt>
          <dd><CountUp :value="total" /> <small>笔</small></dd>
        </div>
        <div class="panel" style="--i: 1">
          <dt>覆盖校区</dt>
          <dd><CountUp :value="data.campuses.length" /> <small>个</small></dd>
        </div>
        <div class="panel" style="--i: 2">
          <dt>开放预约场馆</dt>
          <dd><CountUp :value="openCount" /> <small>/ {{ venueCount }}</small></dd>
        </div>
      </dl>

      <div class="rate-grid stagger">
        <article v-for="(meter, index) in rateMeters" :key="meter.label" class="panel rate-card" :style="{ '--i': index }">
          <span class="metric-label">{{ meter.label }}</span>
          <strong class="rate-value"><CountUp :value="meter.value" :decimals="1" /><small>%</small></strong>
          <span class="meter" :class="meter.tone === 'bad' ? meterClass(meter.value, 30, 50) : ''" aria-hidden="true">
            <i :style="{ width: `${meter.value}%` }"></i>
          </span>
          <span class="metric-sub">{{ meter.hint }}</span>
        </article>
      </div>

      <div class="statistics-grid">
        <section class="panel statistics-panel">
          <div class="chart-heading">
            <h3>预约趋势</h3>
            <p>按预约使用日期统计，含全部审核状态</p>
          </div>
          <LineChart :points="trendPoints" unit=" 笔" />
          <p v-if="total === 0" class="chart-note">所选日期内暂无预约。</p>
        </section>

        <section class="panel statistics-panel">
          <div class="chart-heading">
            <h3>预约状态分布</h3>
            <p>过期与未签到为按时间推算的状态</p>
          </div>
          <DonutChart v-if="statusItems.length" :items="statusItems" unit=" 笔" />
          <p v-else class="chart-note">所选日期内暂无预约。</p>
        </section>
      </div>

      <div class="statistics-grid">
        <section class="panel statistics-panel">
          <div class="chart-heading">
            <h3>场馆预约排行</h3>
            <p>区间内预约量前 8 的场馆</p>
          </div>
          <RankBars v-if="rankingItems.length" :items="rankingItems" unit=" 笔" />
          <p v-else class="chart-note">所选日期内暂无预约。</p>
        </section>

        <section class="panel statistics-panel">
          <div class="chart-heading">
            <h3>运动类型分布</h3>
            <p>按场馆类别统计预约量</p>
          </div>
          <DonutChart v-if="categoryItems.length" :items="categoryItems" unit=" 笔" />
          <p v-else class="chart-note">所选日期内暂无预约。</p>
        </section>
      </div>

      <section class="panel statistics-panel">
        <div class="chart-heading">
          <h3>各校区场馆</h3>
          <p>开放数 / 总数 · 同期预约量</p>
        </div>
        <RankBars v-if="campusItems.length" :items="campusItems" unit=" 笔" :show-rank="false" color="#4a9d7c" />
        <p v-else class="chart-note">暂无场馆记录。</p>
      </section>
    </template>
  </section>

  <!-- ============ 校园服务统计 ============ -->
  <section v-if="data" class="stats-section" aria-labelledby="service-stats-title">
    <div class="section-head">
      <h2 id="service-stats-title">校园服务统计</h2>
      <p class="chart-note">报修、器材、活动与评价的累计运行数据</p>
    </div>

    <div class="statistics-grid">
      <section class="panel statistics-panel">
        <div class="chart-heading">
          <h3>报修工单</h3>
          <p>共 {{ data.repairs.total }} 条，待处理 {{ data.repairs.open }} 条</p>
        </div>
        <DonutChart v-if="repairItems.length" :items="repairItems" unit=" 条" />
        <p v-else class="chart-note">暂无报修工单。</p>
        <div v-if="repairCategoryItems.length" class="sub-chart">
          <h4>报修类别</h4>
          <RankBars :items="repairCategoryItems" unit=" 条" :show-rank="false" />
        </div>
      </section>

      <section class="panel statistics-panel">
        <div class="chart-heading">
          <h3>器材借还</h3>
          <p>共 {{ data.loans.total }} 单，在库器材 {{ data.loans.items }} 种</p>
        </div>
        <DonutChart v-if="loanItems.length" :items="loanItems" unit=" 单" />
        <p v-else class="chart-note">暂无借用记录。</p>
        <div class="sub-chart">
          <h4>库存利用情况</h4>
          <div class="stock-row">
            <span class="metric-label">借出率</span>
            <strong><CountUp :value="data.loans.utilizationRate" :decimals="1" />%</strong>
          </div>
          <span class="meter" :class="meterClass(data.loans.utilizationRate, 70, 90)" aria-hidden="true">
            <i :style="{ width: `${data.loans.utilizationRate}%` }"></i>
          </span>
          <p class="chart-note">可用 {{ data.loans.available }} / 总量 {{ data.loans.stock }} 件</p>
        </div>
      </section>
    </div>

    <dl class="statistics-summary stagger">
      <div class="panel" style="--i: 0">
        <dt>已发布活动</dt>
        <dd><CountUp :value="data.activities.published" /> <small>/ {{ data.activities.total }} 项</small></dd>
        <dd class="summary-note">报名 {{ data.activities.enrollments }} 人次 · 满员率 {{ data.activities.fillRate }}%</dd>
      </div>
      <div class="panel" style="--i: 1">
        <dt>场馆评价</dt>
        <dd><CountUp :value="data.reviews.averageRating" :decimals="1" /> <small>/ 5 分</small></dd>
        <dd class="summary-note">共 {{ data.reviews.total }} 条 · 好评率 {{ data.reviews.positiveRate }}%</dd>
      </div>
      <div class="panel" style="--i: 2">
        <dt>评价回复率</dt>
        <dd><CountUp :value="data.reviews.replyRate" :decimals="1" /> <small>%</small></dd>
        <dd class="summary-note">已回复 {{ data.reviews.replied }} 条</dd>
      </div>
    </dl>
    <section class="panel statistics-panel">
      <div class="chart-heading">
        <h3>场馆评分排行</h3>
        <p>根据全部有效评价计算平均分，满分 5 分，展示前 8 个场馆</p>
      </div>
      <RankBars v-if="ratingItems.length" :items="ratingItems" unit=" 分" />
      <p v-else class="chart-note">暂无场馆评价。</p>
    </section>
  </section>
</template>

<style scoped>
.stats-section {
  margin-bottom: 34px;
}
.section-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
}
.section-head h2 {
  margin: 0;
  font-size: 19px;
}
.monitor-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  font-size: 13px;
  color: var(--muted);
}
.health {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--ink-2);
}
.spin-once {
  animation: spin 0.8s linear infinite;
}

/* ---------- 指标卡 ---------- */
.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}
.metric-card,
.rate-card {
  display: grid;
  gap: 6px;
  align-content: start;
  padding: 17px 19px;
}
.metric-label {
  color: var(--muted);
  font-size: 13px;
}
.metric-value,
.rate-value {
  display: flex;
  align-items: baseline;
  gap: 4px;
  font-size: 26px;
  font-weight: 700;
  line-height: 1.2;
}
.metric-value small,
.rate-value small {
  font-size: 14px;
  font-weight: 500;
  color: var(--muted);
}
.metric-text {
  font-size: 20px;
}
.metric-sub {
  color: var(--muted);
  font-size: 12px;
}

/* ---------- 进度条 ---------- */
.meter {
  display: block;
  height: 6px;
  border-radius: var(--r-pill);
  background: var(--line);
  overflow: hidden;
}
.meter i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--green);
  transform-origin: left center;
  animation: grow-x var(--dur-slow) var(--ease-out) both;
  animation-delay: 180ms;
}
.meter.warn i {
  background: #c7851a;
}
.meter.danger i {
  background: #c0392b;
}

/* ---------- 比率卡 ---------- */
.rate-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}
.rate-value {
  font-size: 22px;
}

/* ---------- 图表布局 ---------- */
.monitor-charts {
  margin-top: 16px;
}
.statistics-panel h3 {
  margin: 0 0 3px;
  font-size: 16px;
}
.sub-chart {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--line);
}
.sub-chart h4 {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--ink-2);
}
.stock-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 6px;
}
.stock-row strong {
  font-size: 18px;
  font-variant-numeric: tabular-nums;
}
.summary-note {
  margin-top: 6px !important;
  font-size: 13px !important;
  font-weight: 400 !important;
  color: var(--muted);
}

@media (max-width: 1100px) {
  .metric-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .rate-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 560px) {
  .metric-grid,
  .rate-grid {
    grid-template-columns: 1fr;
  }
}
</style>
