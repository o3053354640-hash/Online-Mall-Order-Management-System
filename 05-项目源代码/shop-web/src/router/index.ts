import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useUserStore } from '../stores/user'

const USER = ['USER'] as const
const MERCHANT = ['MERCHANT'] as const
const ADMIN = ['ADMIN'] as const
const ALL = ['USER', 'MERCHANT', 'ADMIN'] as const

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { title: '登录' },
  },
  {
    path: '/',
    component: () => import('../layouts/AppLayout.vue'),
    children: [
      { path: '', redirect: () => homePath() },
      {
        path: 'products',
        name: 'products',
        component: () => import('../views/ProductListView.vue'),
        meta: { title: '商品浏览', menu: 'products', roles: USER },
      },
      {
        path: 'products/:id',
        name: 'product-detail',
        component: () => import('../views/ProductDetailView.vue'),
        meta: { title: '商品详情', roles: USER },
      },
      {
        path: 'cart',
        name: 'cart',
        component: () => import('../views/CartView.vue'),
        meta: { title: '购物车', menu: 'cart', roles: USER },
      },
      {
        path: 'checkout',
        name: 'checkout',
        component: () => import('../views/CheckoutView.vue'),
        meta: { title: '确认订单', roles: USER },
      },
      {
        path: 'pay/:orderNo',
        name: 'pay',
        component: () => import('../views/PayMockView.vue'),
        meta: { title: '收银台', roles: USER },
      },
      {
        path: 'orders',
        name: 'orders',
        component: () => import('../views/OrdersView.vue'),
        meta: { title: '我的订单', menu: 'my-orders', roles: USER },
      },
      {
        path: 'orders/:orderNo',
        name: 'order-detail',
        component: () => import('../views/OrderDetailView.vue'),
        meta: { title: '订单详情', roles: ALL },
      },
      {
        path: 'after-sales',
        name: 'after-sales',
        component: () => import('../views/AfterSaleListView.vue'),
        meta: { title: '我的售后', menu: 'my-orders', roles: USER },
      },
      {
        path: 'addresses',
        name: 'addresses',
        component: () => import('../views/AddressesView.vue'),
        meta: { title: '收货地址', menu: 'addresses', roles: USER },
      },
      {
        path: 'merchant/products',
        name: 'merchant-products',
        component: () => import('../views/merchant/ProductAdminView.vue'),
        meta: { title: '商品管理', menu: 'product-admin', roles: MERCHANT },
      },
      {
        path: 'merchant/orders',
        name: 'merchant-orders',
        component: () => import('../views/merchant/OrderAdminView.vue'),
        meta: { title: '订单管理', menu: 'order-admin', roles: MERCHANT },
      },
      {
        path: 'merchant/after-sales',
        name: 'merchant-after-sales',
        component: () => import('../views/merchant/AfterSaleAuditView.vue'),
        meta: { title: '售后审核', menu: 'after-sale-audit', roles: MERCHANT },
      },
      {
        path: 'admin/dashboard',
        name: 'admin-dashboard',
        component: () => import('../views/admin/StatsDashboardView.vue'),
        meta: { title: '统计看板', menu: 'stats-dashboard', roles: ADMIN },
      },
      {
        path: 'admin/reports',
        name: 'admin-reports',
        component: () => import('../views/admin/ReportExportView.vue'),
        meta: { title: '报表导出', menu: 'report-export', roles: ADMIN },
      },
      {
        path: '403',
        name: 'forbidden',
        component: () => import('../views/ErrorView.vue'),
        meta: { title: '无权访问' },
        props: { code: 403 },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('../views/ErrorView.vue'),
    meta: { title: '页面不存在' },
    props: { code: 404 },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/** 按角色给出登录后的默认落地页 */
export function homePath(role?: string | null): string {
  switch (role) {
    case 'MERCHANT':
      return '/merchant/orders'
    case 'ADMIN':
      return '/admin/dashboard'
    default:
      return '/products'
  }
}

router.beforeEach(async (to) => {
  document.title = `${String(to.meta.title || '')} - 在线商城订单管理系统`
  const userStore = useUserStore()
  if (to.path === '/login') {
    return userStore.isLogin ? { path: homePath(userStore.role) } : true
  }
  if (!userStore.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (!userStore.user) {
    try {
      await userStore.fetchMe()
    } catch {
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }
  const roles = to.meta.roles as readonly string[] | undefined
  if (roles && userStore.role && !roles.includes(userStore.role)) {
    return { path: '/403' }
  }
  return true
})

export default router
