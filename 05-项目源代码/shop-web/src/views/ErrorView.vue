<script setup lang="ts">
import { useRouter } from 'vue-router'
import { homePath } from '../router'
import { useUserStore } from '../stores/user'

defineProps<{ code: number }>()

const router = useRouter()
const userStore = useUserStore()

function goHome() {
  router.push(userStore.isLogin ? homePath(userStore.role) : '/login')
}
</script>

<template>
  <div class="error-page">
    <div class="error-code">{{ code }}</div>
    <div class="error-text">{{ code === 403 ? '没有权限访问该页面' : '页面不存在' }}</div>
    <el-button type="primary" @click="goHome">返回首页</el-button>
  </div>
</template>

<style scoped>
.error-page {
  height: 60vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
}
.error-code {
  font-size: 80px;
  font-weight: 700;
  color: #409eff;
}
.error-text {
  font-size: 16px;
  color: #606266;
}
</style>
