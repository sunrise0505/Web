<script setup lang="ts">
import { computed, onMounted, ref } from "vue";
import { ArrowRight, ArrowUpRight, CalendarDays, ClipboardList, Package, Trophy, Users } from "lucide-vue-next";
import BookingTable from "../components/BookingTable.vue";
import { request } from "../api";
import { user } from "../state";
import { hourText } from "../types";
import type { Booking } from "../types";
import type { RepairTicket, Loan, CampusActivity } from "../campus-services";

const resetNotice = ref("");
async function loadResetNotice() {
  try {
    if (admin.value) {
      const accounts = await request<{ resetStatus: string }[]>("/api/admin/users");
      const count = accounts.filter(account => account.resetStatus === "PENDING").length;
      if (count) resetNotice.value = `有 ${count} 条密码重置申请待处理`;
    } else {
      const result = await request<{ status: string }>("/api/profile/password-reset-status");
      if (result.status === "PENDING") resetNotice.value = "你的密码重置申请正在等待管理员处理";
      if (result.status === "RESOLVED") resetNotice.value = "你的密码重置申请已处理，请尽快修改密码";
    }
  } catch {
    resetNotice.value = "密码重置申请状态暂时无法加载";
  }
}

const serviceCards = ref<{ label: string; detail: string; path: string }[]>([]);

async function loadServices() {
  const isAdmin = admin.value;
  const results = await Promise.allSettled([
    request<RepairTicket[]>(isAdmin ? "/api/admin/repairs" : "/api/repairs"),
    request<Loan[]>(isAdmin ? "/api/admin/equipment-loans" : "/api/equipment-loans"),
    request<CampusActivity[]>(isAdmin ? "/api/admin/activities" : "/api/activities"),
  ]);
  const [repairs, loans, activities] = results;
  serviceCards.value = [
    {
      label: "场馆报修", path: "/repairs",
      detail: repairs.status === "fulfilled"
        ? `${isAdmin ? "待受理" : "进行中"} ${repairs.value.filter(item => isAdmin ? item.status === "SUBMITTED" : ["SUBMITTED", "PROCESSING"].includes(item.status)).length} 条`
        : "数据加载失败，点击查看",
    },
    {
      label: "器材借还", path: "/equipment",
      detail: loans.status === "fulfilled"
        ? `${isAdmin ? "待审核或发放" : "进行中"} ${loans.value.filter(item => isAdmin ? ["PENDING", "APPROVED"].includes(item.status) : ["PENDING", "APPROVED", "ISSUED"].includes(item.status)).length} 条`
        : "数据加载失败，点击查看",
    },
    {
      label: "体育活动", path: "/activities",
      detail: activities.status === "fulfilled"
        ? `${isAdmin ? "已发布活动" : "已报名活动"} ${activities.value.filter(item => isAdmin ? item.published : item.myEnrollment === "ENROLLED").length} 项`
        : "数据加载失败，点击查看",
    },
  ];
}

const admin = computed(() => user.value?.role === "ADMIN");
const adminLinks = [
  { path: "/venues", label: "场馆预约", description: "查看场馆与预约情况", icon: CalendarDays },
  { path: "/repairs", label: "场馆报修", description: "受理并处理报修工单", icon: ClipboardList },
  { path: "/equipment", label: "器材借还", description: "管理器材与借还申请", icon: Package },
  { path: "/activities", label: "体育活动", description: "发布活动并查看报名", icon: Trophy },
  { path: "/accounts", label: "用户管理", description: "管理账号与密码申请", icon: Users },
];
const studentLinks = computed(() => [
  { path: "/venues", label: "场馆预约", detail: "查看场馆并预约时段", icon: CalendarDays },
  { path: "/repairs", label: "场馆报修", detail: serviceCards.value.find(card => card.path === "/repairs")?.detail ?? "提交与查看报修", icon: ClipboardList },
  { path: "/equipment", label: "器材借还", detail: serviceCards.value.find(card => card.path === "/equipment")?.detail ?? "申请借用与查看记录", icon: Package },
  { path: "/activities", label: "体育活动", detail: serviceCards.value.find(card => card.path === "/activities")?.detail ?? "查看与报名活动", icon: Trophy },
]);
const bookings = ref<Booking[]>([]);
const loading = ref(true);
const error = ref("");
const refreshError = ref("");
const now = ref(new Date());
let refreshVersion = 0;

const zone = "Asia/Shanghai";
const monthDay = new Intl.DateTimeFormat("zh-CN", {
  timeZone: zone,
  month: "long",
  day: "numeric",
});
const month = new Intl.DateTimeFormat("zh-CN", {
  timeZone: zone,
  month: "numeric",
});
const day = new Intl.DateTimeFormat("zh-CN", {
  timeZone: zone,
  day: "numeric",
});
const weekday = new Intl.DateTimeFormat("zh-CN", {
  timeZone: zone,
  weekday: "long",
});
const time = new Intl.DateTimeFormat("en-GB", {
  timeZone: zone,
  hour: "2-digit",
  minute: "2-digit",
});
const minute = 60_000;

function startsAt(booking: Booking) {
  return new Date(`${booking.date}T${hourText(booking.startHour)}:00+08:00`);
}

const schedule = computed(() =>
  bookings.value
    .map((booking) => ({ booking, start: startsAt(booking) }))
    .sort(
      (first, second) =>
        first.start.getTime() - second.start.getTime() ||
        first.booking.id - second.booking.id,
    ),
);
const next = computed(() =>
  schedule.value.find(
    ({ booking, start }) =>
      booking.status === "APPROVED" &&
      start.getTime() + booking.durationHours * 60 * minute >
        now.value.getTime(),
  ),
);
const pending = computed(() =>
  schedule.value.filter(
    ({ booking, start }) => booking.status === "PENDING" && start > now.value,
  ),
);
const recent = computed(() =>
  bookings.value
    .filter(({ status }) => status !== "PENDING" && status !== "APPROVED")
    .slice(0, 5),
);
const lastBookable = computed(
  () => new Date(now.value.getTime() + 14 * 24 * 60 * minute),
);

async function refresh(initial = false) {
  const version = ++refreshVersion;
  if (initial) {
    loading.value = true;
    error.value = "";
  }
  try {
    const data = await request<Booking[]>("/api/bookings");
    if (version !== refreshVersion) return;
    bookings.value = data;
    now.value = new Date();
    refreshError.value = "";
  } catch (e) {
    if (version !== refreshVersion) return;
    if (initial) error.value = (e as Error).message;
    else refreshError.value = (e as Error).message;
  } finally {
    if (initial && version === refreshVersion) loading.value = false;
  }
}

function updated(booking: Booking) {
  bookings.value = bookings.value.map((item) =>
    item.id === booking.id ? booking : item,
  );
  void refresh();
}

onMounted(() => {
  if (!admin.value) {
    void refresh(true);
    void loadServices();
  }
  void loadResetNotice();
});
</script>

<template>
  <div class="page-heading">
    <h1>工作台</h1>
  </div>
  <p v-if="resetNotice" class="panel" style="padding: 14px 18px; margin-bottom: 20px" role="status">
    {{ resetNotice }} <RouterLink :to="admin ? '/accounts' : '/profile'">{{ admin ? '查看申请' : '个人资料' }}</RouterLink>
  </p>
  <div v-if="admin" class="admin-shortcuts" aria-label="管理快捷入口">
    <RouterLink v-for="item in adminLinks" :key="item.path" :to="item.path" class="admin-shortcut">
      <span class="admin-shortcut-icon"><component :is="item.icon" :size="25" aria-hidden="true" /></span>
      <span class="admin-shortcut-copy"><strong>{{ item.label }}</strong><span>{{ item.description }}</span></span>
      <ArrowUpRight class="admin-shortcut-arrow" :size="19" aria-hidden="true" />
    </RouterLink>
  </div>
  <template v-else>
  <div class="admin-shortcuts student-shortcuts" aria-label="学生快捷入口">
    <RouterLink v-for="item in studentLinks" :key="item.path" :to="item.path" class="admin-shortcut">
      <span class="admin-shortcut-icon"><component :is="item.icon" :size="25" aria-hidden="true" /></span>
      <span class="admin-shortcut-copy"><strong>{{ item.label }}</strong><span>{{ item.detail }}</span></span>
      <ArrowUpRight class="admin-shortcut-arrow" :size="19" aria-hidden="true" />
    </RouterLink>
  </div>
  <div v-if="error" class="error-state" role="alert">
    {{ error
    }}<button class="button secondary" @click="refresh(true)">重新加载</button>
  </div>
  <div v-else-if="loading" class="loading-state" role="status">
    正在加载预约…
  </div>
  <template v-else>
    <p v-if="refreshError" class="form-error" role="status">
      刷新预约失败。{{ refreshError }}
    </p>
    <BookingTable
      :bookings="recent"
      :show-actions="false"
      @updated="updated"
      @refresh="refresh()"
    >
      <template #summary="{ busy, act }">
        <div class="workbench-grid">
          <div>
            <section aria-labelledby="next-booking">
              <h2 id="next-booking">下一场预约</h2>
              <div v-if="next" class="next-booking">
                <time class="next-date" :datetime="next.booking.date">
                  <span>{{ month.format(next.start) }}</span>
                  <strong>{{
                    day.format(next.start).replace("日", "")
                  }}</strong>
                  <span>{{ weekday.format(next.start) }}</span>
                </time>
                <div class="next-details">
                  <div class="next-time-row">
                    <strong class="next-time"
                      >{{ hourText(next.booking.startHour) }}–{{
                        hourText(
                          next.booking.startHour + next.booking.durationHours,
                        )
                      }}</strong
                    >
                    <span class="status-badge APPROVED">已通过</span>
                  </div>
                  <h3>{{ next.booking.venueName }}</h3>
                  <p>
                    {{ next.booking.purpose }} ·
                    {{ next.booking.participants }} 人
                  </p>
                  <div class="next-actions">
                    <button
                      v-if="next.booking.availableActions.includes('check-in')"
                      type="button"
                      class="button primary"
                      :disabled="busy !== null"
                      @click="act(next.booking, 'check-in')"
                    >
                      立即签到
                    </button>
                    <span v-else class="check-in-note">
                      {{
                        time.format(next.start.getTime() - 15 * minute)
                      }}
                      开始签到
                    </span>
                    <button
                      v-if="next.booking.availableActions.includes('cancel')"
                      type="button"
                      class="plain-action"
                      :disabled="busy !== null"
                      @click="act(next.booking, 'cancel')"
                    >
                      取消预约
                    </button>
                  </div>
                </div>
              </div>
              <p v-else class="workbench-empty">暂无已通过的预约。</p>
            </section>
            <section
              class="workbench-pending"
              aria-labelledby="pending-bookings"
            >
              <div class="workbench-section-title">
                <h2 id="pending-bookings">待审核</h2>
                <span class="muted">{{ pending.length }} 条</span>
              </div>
              <ul v-if="pending.length" class="pending-list">
                <li
                  v-for="{ booking, start } in pending.slice(0, 3)"
                  :key="booking.id"
                >
                  <div>
                    <strong>{{ booking.venueName }}</strong>
                    <p>
                      {{ monthDay.format(start) }}
                      {{ hourText(booking.startHour) }}–{{
                        hourText(booking.startHour + booking.durationHours)
                      }}
                    </p>
                  </div>
                  <span class="pending-expiry"
                    >{{ hourText(booking.startHour) }} 前未审核将过期</span
                  >
                  <span class="status-badge PENDING">待审核</span>
                </li>
              </ul>
              <p v-else class="workbench-empty">暂无待审核预约。</p>
              <RouterLink
                v-if="pending.length > 3"
                to="/bookings?status=PENDING"
                class="workbench-more"
              >
                查看全部待审核预约 <ArrowRight :size="16" aria-hidden="true" />
              </RouterLink>
            </section>
          </div>
          <aside class="workbench-rules" aria-labelledby="booking-rules">
            <h2 id="booking-rules">预约须知</h2>
            <dl>
              <div>
                <dt>开放预约日期</dt>
                <dd class="bookable-dates">
                  {{ monthDay.format(now) }} –
                  {{ monthDay.format(lastBookable) }}
                </dd>
              </div>
              <div>
                <dt>签到时间</dt>
                <dd>开始前 15 分钟至结束前</dd>
              </div>
              <div>
                <dt>取消预约</dt>
                <dd>预约开始前可取消</dd>
              </div>
            </dl>
          </aside>
        </div>
        <section
          class="workbench-history-heading"
          aria-labelledby="recent-bookings"
        >
          <h2 id="recent-bookings">近期记录</h2>
          <RouterLink to="/bookings" class="workbench-more">
            全部记录 <ArrowRight :size="16" aria-hidden="true" />
          </RouterLink>
        </section>
      </template>
    </BookingTable>
  </template>
  </template>
</template>

<style scoped>
.admin-shortcuts { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 18px; }
.admin-shortcut { display: flex; position: relative; align-items: flex-start; gap: 18px; min-height: 164px; padding: 26px; border: 1px solid var(--line); border-radius: 10px; background: #fff; color: inherit; text-decoration: none; transition: border-color .2s, box-shadow .2s; }
.admin-shortcut:hover { border-color: var(--green); box-shadow: 0 8px 22px #4c20220d; }
.admin-shortcut:focus-visible { outline: 2px solid var(--green); outline-offset: 3px; }
.admin-shortcut-icon { display: grid; place-items: center; flex: none; width: 48px; height: 48px; border-radius: 10px; color: var(--green); background: var(--green-soft); }
.admin-shortcut-copy { display: flex; flex-direction: column; gap: 9px; padding-top: 2px; }
.admin-shortcut-copy strong { font-size: 19px; }
.admin-shortcut-copy span { color: var(--muted); font-size: 14px; }
.admin-shortcut-arrow { position: absolute; right: 20px; top: 20px; color: var(--muted); }
@media (max-width: 900px) { .admin-shortcuts { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 560px) { .admin-shortcuts { grid-template-columns: 1fr; } .admin-shortcut { min-height: 125px; } }
.student-shortcuts { grid-template-columns: repeat(2, minmax(0, 1fr)); margin-bottom: 30px; }
@media (max-width: 560px) { .student-shortcuts { grid-template-columns: 1fr; } }
</style>
