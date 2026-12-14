<script setup lang="ts">
import { ref, onMounted, onUnmounted, computed, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { Bell, LogOut } from "lucide-vue-next";
import { user, logout, notify } from "../state";
import { request } from "../api";
import UserAvatar from "./UserAvatar.vue";
import { latestLostId, seenLostId, refreshUnreadCount, unreadCount } from "../community";

const route = useRoute();
const router = useRouter();
const demo = ref(false);
const inProject = computed(() => ["/project", "/team"].includes(route.path));
const venueLinks = computed(() => [
  { path: "/venues", label: "场馆预约" },
  { path: "/bookings", label: "预约记录" },
  { path: "/reviews", label: user.value?.role === "ADMIN" ? "评价管理" : "我的评价" },
  { path: "/statistics", label: "数据统计" },
  ...(user.value?.role === "ADMIN"
    ? [
        { path: "/manage", label: "场馆管理" },
      ]
    : []),
]);
const inVenues = computed(() => venueLinks.value.some(link => link.path === route.path));
const privateLinks = [
  { path: "/", label: "工作台" },
  { path: "/venues", label: "场馆预约" },
  { path: "/repairs", label: "场馆报修" },
  { path: "/equipment", label: "器材借还" },
  { path: "/activities", label: "体育活动" },
  { path: "/lost-found", label: "失物招领" },
  { path: "/volunteering", label: "志愿服务" },
];
const links = computed(() => [
  ...(user.value ? privateLinks : []),
  ...(user.value?.role === "ADMIN" ? [{ path: "/accounts", label: "用户管理" }] : []),
  { path: "/project", label: "项目与团队" },
]);
const date = new Intl.DateTimeFormat("zh-CN", {
  timeZone: "Asia/Shanghai",
  month: "long",
  day: "numeric",
  weekday: "short",
}).format(new Date());

function refreshVisibleMessages() {
  if (!document.hidden) void refreshUnreadCount();
}
let messageTimer: number;
watch(() => user.value?.id, refreshVisibleMessages);
watch(() => route.path, refreshVisibleMessages);

onMounted(async () => {
  refreshVisibleMessages();
  messageTimer = window.setInterval(refreshVisibleMessages, 30000);
  document.addEventListener("visibilitychange", refreshVisibleMessages);
  if (!user.value) return;
  try {
    demo.value = (await request<{ demo: boolean }>("/api/system")).demo;
  } catch (e) {
    notify((e as Error).message, true);
  }
});

onUnmounted(() => {
  window.clearInterval(messageTimer);
  document.removeEventListener("visibilitychange", refreshVisibleMessages);
});

async function signout() {
  try {
    await logout();
    await router.replace("/login");
  } catch (e) {
    notify((e as Error).message, true);
  }
}
</script>

<template>
  <header class="campus-header">
    <div class="campus-container campus-header-inner">
      <RouterLink :to="user ? '/' : '/project'" class="campus-brand">
        <img src="/sdu-emblem.png" width="46" height="46" alt="" />
        <strong>山东大学</strong>
        <span>校园体育服务平台</span>
      </RouterLink>
      <span v-if="demo" class="campus-demo">课程演示</span>
      <div v-if="user" class="campus-account">
        <time>{{ date }}</time>
        <RouterLink to="/notifications" class="campus-message-link"
          :aria-label="unreadCount ? `消息中心，${unreadCount} 条未读` : '消息中心'"
          :aria-current="route.path === '/notifications' ? 'page' : undefined"
          title="消息中心">
          <Bell :size="20" aria-hidden="true" />
          <span v-if="unreadCount" aria-hidden="true">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
        </RouterLink>
        <RouterLink to="/profile" class="campus-account-link" aria-label="个人资料">
          <UserAvatar :user="user" />
          <span class="campus-user">{{ user.displayName }}</span>
        </RouterLink>
        <button
          type="button"
          class="campus-logout"
          aria-label="退出登录"
          @click="signout"
        >
          <LogOut :size="17" aria-hidden="true" /><span>退出</span>
        </button>
      </div>
      <div v-else class="campus-account"><RouterLink class="button primary" to="/login">登录</RouterLink></div>
    </div>
  </header>
  <nav class="campus-nav" aria-label="主导航">
    <div class="campus-container campus-nav-links">
      <RouterLink
        v-for="link in links"
        :key="link.path"
        :to="link.path"
        :aria-current="route.path === link.path || (link.path === '/project' && inProject) || (link.path === '/venues' && inVenues) ? 'page' : undefined"
        ><span>{{ link.label }}<span v-if="link.path === '/lost-found' && latestLostId > seenLostId" class="lost-dot" role="status" aria-label="有新的失物信息"></span></span></RouterLink
      >
    </div>
  </nav>
  <nav v-if="inVenues" class="campus-nav campus-subnav" aria-label="场馆预约导航">
    <div class="campus-container campus-nav-links">
      <RouterLink v-for="link in venueLinks" :key="link.path" :to="link.path">{{ link.label }}</RouterLink>
    </div>
  </nav>
  <nav v-if="inProject" class="campus-nav campus-subnav" aria-label="项目与团队导航">
    <div class="campus-container campus-nav-links">
      <RouterLink to="/project">项目展示</RouterLink>
      <RouterLink to="/team">团队成员</RouterLink>
    </div>
  </nav>
  <main class="campus-container campus-page">
    <RouterView v-slot="{ Component }">
      <Transition name="page-fade" mode="out-in">
        <component :is="Component" :key="route.path" />
      </Transition>
    </RouterView>
  </main>
  <footer class="campus-footer"><div class="campus-container">© 2026 山东大学 Web 技术课程第 11 组</div></footer>
</template>

<style scoped>
.lost-dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-left: 4px;
  border-radius: 50%;
  background: #c53c39;
  vertical-align: super;
}
</style>
