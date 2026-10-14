import { createRouter, createWebHistory } from 'vue-router'
import { TOKEN_KEY } from '@/api/request'

const routes = [
  {
    path: '/',
    name: 'Landing',
    component: () => import('@/views/Landing.vue'),
    meta: { title: '首页' },
  },
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录' },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/Register.vue'),
    meta: { title: '注册' },
  },
  {
    // 布局壳挂在 /home 下,兄弟业务页用绝对子路径,URL 保持 /resources 形式
    path: '/home',
    component: () => import('@/layout/BasicLayout.vue'),
    children: [
      {
        path: '',
        name: 'Home',
        component: () => import('@/views/Home.vue'),
        meta: { title: '工作台', group: '概览' },
      },
      // ↓ 业务模块页:开发时把 component 换成真实页面即可,菜单在 config/menu.js 同步
      {
        path: '/resources',
        name: 'Resources',
        component: () => import('@/views/Resources.vue'),
        meta: { title: '课程与场地', group: '训练服务' },
      },
      {
        path: '/bookings',
        name: 'Bookings',
        component: () => import('@/views/Bookings.vue'),
        meta: { title: '我的预约', group: '训练服务' },
      },
      {
        path: '/qa',
        name: 'SmartQA',
        component: () => import('@/views/SmartQA.vue'),
        meta: { title: '智能问答', group: '训练服务' },
      },
      {
        path: '/messages',
        name: 'Messages',
        component: () => import('@/views/Messages.vue'),
        meta: { title: '消息通知', group: '我的' },
      },
      {
        path: '/profile',
        name: 'Profile',
        component: () => import('@/views/Profile.vue'),
        meta: { title: '个人中心', group: '我的' },
      },
      {
        path: '/my/reviews',
        name: 'MyReviews',
        component: () => import('@/views/MyReviews.vue'),
        meta: { title: '我的评价', group: '我的' },
      },
      {
        path: '/coach/invites',
        name: 'CoachInvites',
        component: () => import('@/views/CoachInvites.vue'),
        meta: { title: '排课邀请', group: '教练工作台' },
      },
      {
        path: '/coach/schedule',
        name: 'CoachSchedule',
        component: () => import('@/views/CoachSchedule.vue'),
        meta: { title: '我的排班', group: '教练工作台' },
      },
      {
        path: '/coach/audits',
        name: 'CoachAudits',
        component: () => import('@/views/CoachAudits.vue'),
        meta: { title: '预约确认', group: '教练工作台' },
      },
      {
        path: '/coach/checkin',
        name: 'CoachCheckin',
        component: () => import('@/views/CoachCheckin.vue'),
        meta: { title: '签到核销', group: '教练工作台' },
      },
      {
        path: '/coach/reviews',
        name: 'CoachReviews',
        component: () => import('@/views/CoachReviews.vue'),
        meta: { title: '我的评价', group: '教练工作台' },
      },
      {
        path: '/admin/resources',
        name: 'ResourceManage',
        component: () => import('@/views/ResourceManage.vue'),
        meta: { title: '资源管理', group: '管理后台' },
      },
      {
        path: '/admin/slot-templates',
        name: 'SlotTemplates',
        component: () => import('@/views/SlotTemplates.vue'),
        meta: { title: '时段模板', group: '管理后台' },
      },
      {
        path: '/admin/audits',
        name: 'AdminAudits',
        component: () => import('@/views/AdminAudits.vue'),
        meta: { title: '预约审核', group: '管理后台' },
      },
      {
        path: '/admin/kb',
        name: 'KbManage',
        component: () => import('@/views/KbManage.vue'),
        meta: { title: '知识库管理', group: '管理后台' },
      },
      {
        path: '/admin/stats',
        name: 'AdminStats',
        component: () => import('@/views/AdminStats.vue'),
        meta: { title: '数据统计', group: '管理后台' },
      },
      {
        path: '/admin/users',
        name: 'UserManage',
        component: () => import('@/views/UserManage.vue'),
        meta: { title: '用户管理', group: '管理后台' },
      },
      {
        path: '/admin/logs',
        name: 'OperationLogs',
        component: () => import('@/views/OperationLogs.vue'),
        meta: { title: '操作日志', group: '管理后台' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 游客可看首页/登录/注册;其余页面需要登录;已登录访问首页与认证页时进工作台
router.beforeEach(to => {
  const hasToken = !!localStorage.getItem(TOKEN_KEY)
  const isAuthPage = to.path === '/login' || to.path === '/register'
  if (!hasToken && !isAuthPage && to.path !== '/') {
    return { path: '/login' }
  }
  // 已登录访问 / 或登录/注册页均不拦截:门户按钮对所有人可见,也支持切换账号
  return true
})

router.afterEach(to => {
  document.title = to.meta.title ? `${to.meta.title} - 智练健身` : '智练健身'
})

export default router
