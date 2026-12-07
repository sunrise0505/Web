<script setup lang="ts">
import { ref, onMounted, onUnmounted, computed, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { Bell, LogOut } from "lucide-vue-next";
import { user, logout, notify } from "../state";
import { request } from "../api";
import { refreshUnreadCount, unreadCount } from "../community";

const route = useRoute();
const router = useRouter();
const demo = ref(false);
const links = computed(() => [
  { path: "/", label: "工作台" },
  {
    path: "/venues",
    label: user.value?.role === "ADMIN" ? "场馆浏览" : "场馆预约",
  },
  { path: "/bookings", label: "预约记录" },
  { path: "/reviews", label: user.value?.role === "ADMIN" ? "评价管理" : "我的评价" },
  ...(user.value?.role === "ADMIN"
    ? [{ path: "/manage", label: "场馆管理" }]
    : []),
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
      <RouterLink to="/" class="campus-brand">
        <img src="/sdu-emblem.png" width="46" height="46" alt="" />
        <strong>山东大学</strong>
        <span>场馆预约系统</span>
      </RouterLink>
      <span v-if="demo" class="campus-demo">课程演示</span>
      <div class="campus-account">
        <time>{{ date }}</time>
        <RouterLink to="/notifications" class="campus-message-link"
          :aria-label="unreadCount ? `消息中心，${unreadCount} 条未读` : '消息中心'"
          :aria-current="route.path === '/notifications' ? 'page' : undefined"
          title="消息中心">
          <Bell :size="20" aria-hidden="true" />
          <span v-if="unreadCount" aria-hidden="true">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
        </RouterLink>
        <span class="campus-avatar" aria-hidden="true">{{
          user?.displayName.slice(0, 1)
        }}</span>
        <span class="campus-user">{{ user?.displayName }}</span>
        <button
          type="button"
          class="campus-logout"
          aria-label="退出登录"
          @click="signout"
        >
          <LogOut :size="17" aria-hidden="true" /><span>退出</span>
        </button>
      </div>
    </div>
  </header>
  <nav class="campus-nav" aria-label="主导航">
    <div class="campus-container campus-nav-links">
      <RouterLink
        v-for="link in links"
        :key="link.path"
        :to="link.path"
        :aria-current="route.path === link.path ? 'page' : undefined"
        >{{ link.label }}</RouterLink
      >
    </div>
  </nav>
  <main class="campus-container campus-page"><RouterView /></main>
</template>
