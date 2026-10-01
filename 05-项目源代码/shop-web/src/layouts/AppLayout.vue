<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Expand,
  Fold,
  Goods,
  ShoppingCart,
  Tickets,
  Location,
  Box,
  Van,
  Service,
  DataAnalysis,
  Download,
  SwitchButton,
} from '@element-plus/icons-vue'
import { useUserStore } from '../stores/user'
import { homePath } from '../router'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const ROLE_LABEL: Record<string, string> = {
  USER: '用户',
  MERCHANT: '商家',
  ADMIN: '管理员',
}

interface MenuItem {
  key: string
  title: string
  path: string
  icon: unknown
}

const MENU_DEFS: MenuItem[] = [
  { key: 'products', title: '商品浏览', path: '/products', icon: Goods },
  { key: 'cart', title: '购物车', path: '/cart', icon: ShoppingCart },
  { key: 'my-orders', title: '我的订单', path: '/orders', icon: Tickets },
  { key: 'addresses', title: '收货地址', path: '/addresses', icon: Location },
  { key: 'product-admin', title: '商品管理', path: '/merchant/products', icon: Box },
  { key: 'order-admin', title: '订单管理', path: '/merchant/orders', icon: Van },
  { key: 'after-sale-audit', title: '售后审核', path: '/merchant/after-sales', icon: Service },
  { key: 'stats-dashboard', title: '统计看板', path: '/admin/dashboard', icon: DataAnalysis },
  { key: 'report-export', title: '报表导出', path: '/admin/reports', icon: Download },
]

/** 后端下发的菜单 key 与路由 meta.menu 对应 */
const menus = computed<MenuItem[]>(() => {
  return MENU_DEFS.filter((m) => userStore.hasMenu(m.key))
})

const activePath = computed(() => route.path)
const collapsed = ref(false)

function onSelect(path: string) {
  router.push(path)
}

function onLogout() {
  userStore.logout()
  router.push('/login')
}
</script>

<template>
  <el-container class="app-shell">
    <el-aside :width="collapsed ? '64px' : '200px'" class="app-aside">
      <div class="app-logo" @click="router.push(homePath(userStore.role))">
        <el-icon :size="22"><ShoppingCart /></el-icon>
        <span v-if="!collapsed">商城订单管理</span>
      </div>
      <el-menu
        :default-active="activePath"
        :collapse="collapsed"
        @select="onSelect"
      >
        <el-menu-item v-for="m in menus" :key="m.key" :index="m.path">
          <el-icon><component :is="m.icon" /></el-icon>
          <template #title>{{ m.title }}</template>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="app-header">
        <div class="header-left">
          <el-icon class="collapse-btn" @click="collapsed = !collapsed">
            <Fold v-if="!collapsed" /><Expand v-else />
          </el-icon>
          <span class="page-title">{{ route.meta.title }}</span>
        </div>
        <div class="header-right">
          <el-tag size="small" effect="plain">{{ ROLE_LABEL[userStore.role || ''] || userStore.role }}</el-tag>
          <span class="nickname">{{ userStore.user?.nickname }}</span>
          <el-tooltip content="退出登录">
            <el-icon class="logout-btn" @click="onLogout"><SwitchButton /></el-icon>
          </el-tooltip>
        </div>
      </el-header>
      <el-main class="app-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.app-shell {
  height: 100%;
}
.app-aside {
  background: #fff;
  border-right: 1px solid #e4e7ed;
  transition: width 0.2s;
  overflow-x: hidden;
}
.app-logo {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  font-weight: 700;
  color: #409eff;
  cursor: pointer;
  border-bottom: 1px solid #e4e7ed;
  white-space: nowrap;
}
.app-aside :deep(.el-menu) {
  border-right: none;
}
.app-header {
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 16px;
}
.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}
.collapse-btn {
  cursor: pointer;
  font-size: 18px;
  color: #606266;
}
.page-title {
  font-size: 15px;
  font-weight: 600;
}
.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}
.nickname {
  font-size: 14px;
  color: #303133;
}
.logout-btn {
  cursor: pointer;
  font-size: 18px;
  color: #606266;
}
.logout-btn:hover {
  color: #f56c6c;
}
.app-main {
  padding: 16px;
  overflow-y: auto;
}
</style>
