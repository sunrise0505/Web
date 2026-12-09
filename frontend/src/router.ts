import { createRouter, createWebHashHistory } from 'vue-router'
import { restoreSession, user } from './state'
import LoginView from './views/LoginView.vue'
import AppLayout from './components/AppLayout.vue'
const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', component: LoginView },
    {
      path: '/register',
      component: () => import('./views/AccountAccessView.vue'),
      meta: { title: '注册学生账号', public: true, accountAccess: true },
    },
    {
      path: '/',
      component: AppLayout,
      children: [
        {
          path: '',
          component: () => import('./views/DashboardView.vue'),
          meta: { title: '工作台' },
        },
        {
          path: 'venues',
          component: () => import('./views/VenuesView.vue'),
          meta: { title: '场馆预约' },
        },
        {
          path: 'bookings',
          component: () => import('./views/BookingsView.vue'),
          meta: { title: '预约记录' },
        },
        {
          path: 'manage',
          component: () => import('./views/ManageView.vue'),
          meta: { title: '场馆管理', admin: true },
        },
        {
          path: 'statistics',
          component: () => import('./views/StatisticsView.vue'),
          meta: { title: '数据统计' },
        },
        {
          path: 'project',
          component: () => import('./views/ProjectView.vue'),
          meta: { title: '项目展示', public: true },
        },
        {
          path: 'team',
          component: () => import('./views/TeamView.vue'),
          meta: { title: '团队及成员', public: true },
        },
        {
          path: 'profile',
          component: () => import('./views/ProfileView.vue'),
          meta: { title: '个人资料' },
        },
        {
          path: 'repairs',
          component: () => import('./views/RepairsView.vue'),
          meta: { title: '场馆报修' },
        },
        {
          path: 'equipment',
          component: () => import('./views/EquipmentView.vue'),
          meta: { title: '器材借还' },
        },
        {
          path: 'activities',
          component: () => import('./views/ActivitiesView.vue'),
          meta: { title: '校内体育活动' },
        },
        {
          path: 'lost-found',
          component: () => import('./views/LostFoundView.vue'),
          meta: { title: '场馆失物招领' },
        },
        {
          path: 'volunteering',
          component: () => import('./views/VolunteeringView.vue'),
          meta: { title: '体育志愿服务' },
        },
        {
          path: 'accounts',
          component: () => import('./views/AccountsView.vue'),
          meta: { title: '用户管理', admin: true },
        },
        {
          path: 'notifications',
          component: () => import('./views/NotificationsView.vue'),
          meta: { title: '消息中心' },
        },
        {
          path: 'reviews',
          component: () => import('./views/ReviewsView.vue'),
          meta: { title: '场馆评价' },
        },
        {
          path: 'venues/:venueId/reviews',
          component: () => import('./views/ReviewsView.vue'),
          meta: { title: '场馆评价' },
        },
      ],
    },
    { path: '/recover', redirect: '/login' },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})
router.beforeEach(async (to) => {
  await restoreSession()
  if (!user.value && to.path !== '/login' && !to.meta.public) return '/login'
  if (user.value && (to.path === '/login' || to.meta.accountAccess)) return '/'
  if (to.meta.admin && user.value?.role !== 'ADMIN') return '/'
})
window.addEventListener('session-expired', () => {
  user.value = null
  void router.replace('/login')
})
router.afterEach((to) => {
  const title = to.path === '/venues' && user.value?.role === 'ADMIN' ? '场馆浏览' : to.meta.title || '登录'
  document.title = `${title} - 山东大学校园体育服务平台`
})
export default router
