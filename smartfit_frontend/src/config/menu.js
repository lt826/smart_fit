import {
  Bell,
  CalendarClock,
  BookOpen,
  Boxes,
  CalendarCheck,
  CalendarRange,
  ClipboardCheck,
  ClipboardList,
  Clock,
  Dumbbell,
  LayoutDashboard,
  ScanLine,
  ScrollText,
  Star,
  TrendingUp,
  UserRound,
  Users,
} from 'lucide-vue-next'

/**
 * 全站菜单与路由的单一来源:roles 为 'all' 或角色数组
 * 新增页面的步骤:这里加一项 → router 加一条 children(同名 path)
 */
export const menuGroups = [
  {
    label: '概览',
    items: [
      { path: '/home', title: '工作台', icon: LayoutDashboard, roles: 'all' },
    ],
  },
  {
    label: '训练服务',
    items: [
      { path: '/resources', title: '课程与场地', icon: Dumbbell, roles: ['member'] },
      { path: '/bookings', title: '我的预约', icon: CalendarCheck, roles: ['member'] },
      { path: '/qa', title: '智能问答', icon: BookOpen, roles: 'all' },
    ],
  },
  {
    label: '我的',
    items: [
      { path: '/messages', title: '消息通知', icon: Bell, roles: 'all' },
      { path: '/profile', title: '个人中心', icon: UserRound, roles: 'all' },
      { path: '/my/reviews', title: '我的评价', icon: Star, roles: ['member'] },
    ],
  },
  {
    label: '教练工作台',
    items: [
      { path: '/coach/invites', title: '排课邀请', icon: CalendarClock, roles: ['coach'] },
      { path: '/coach/schedule', title: '我的排班', icon: CalendarRange, roles: ['coach'] },
      { path: '/coach/audits', title: '预约确认', icon: ClipboardCheck, roles: ['coach'] },
      { path: '/coach/checkin', title: '签到核销', icon: ScanLine, roles: ['coach'] },
      { path: '/coach/reviews', title: '我的评价', icon: Star, roles: ['coach'] },
    ],
  },
  {
    label: '管理后台',
    items: [
      { path: '/admin/resources', title: '资源管理', icon: Boxes, roles: ['admin'] },
      { path: '/admin/slot-templates', title: '时段模板', icon: Clock, roles: ['admin'] },
      { path: '/admin/audits', title: '预约审核', icon: ClipboardList, roles: ['admin'] },
      { path: '/admin/kb', title: '知识库管理', icon: BookOpen, roles: ['admin'] },
      { path: '/admin/stats', title: '数据统计', icon: TrendingUp, roles: ['admin'] },
      { path: '/admin/users', title: '用户管理', icon: Users, roles: ['admin'] },
      { path: '/admin/logs', title: '操作日志', icon: ScrollText, roles: ['admin'] },
    ],
  },
]

/** 按角色过滤后的菜单(侧边栏渲染用) */
export function menuGroupsForRole(role) {
  return menuGroups
    .map(group => ({
      ...group,
      items: group.items.filter(item => item.roles === 'all' || item.roles.includes(role)),
    }))
    .filter(group => group.items.length > 0)
}
