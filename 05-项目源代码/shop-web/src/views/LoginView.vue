<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useUserStore } from '../stores/user'
import { homePath } from '../router'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const form = reactive({ username: '', password: '' })

const tab = ref<'login' | 'register'>('login')

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

const regFormRef = ref<FormInstance>()
const regLoading = ref(false)
const regForm = reactive({ username: '', nickname: '', password: '', confirm: '' })

const regRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{4,32}$/, message: '4-32 位字母、数字或下划线', trigger: 'blur' },
  ],
  nickname: [{ max: 32, message: '昵称最长 32 个字符', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度 6-32 位', trigger: 'blur' },
  ],
  confirm: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) =>
        value === regForm.password ? callback() : callback(new Error('两次输入的密码不一致')),
      trigger: 'blur',
    },
  ],
}

const DEMO_ACCOUNTS = [
  { label: '用户 user01', username: 'user01', password: 'User@123' },
  { label: '商家 merchant', username: 'merchant', password: 'Merchant@123' },
  { label: '管理员 admin', username: 'admin', password: 'Admin@123' },
]

async function onSubmit() {
  await formRef.value?.validate()
  loading.value = true
  try {
    await userStore.login(form.username, form.password)
    ElMessage.success(`欢迎，${userStore.user?.nickname}`)
    const redirect = route.query.redirect as string | undefined
    router.push(redirect && redirect.startsWith('/') ? redirect : homePath(userStore.role))
  } finally {
    loading.value = false
  }
}

async function onRegister() {
  await regFormRef.value?.validate()
  regLoading.value = true
  try {
    await userStore.register(regForm.username, regForm.password, regForm.nickname || undefined)
    ElMessage.success(`注册成功，欢迎 ${userStore.user?.nickname}`)
    const redirect = route.query.redirect as string | undefined
    router.push(redirect && redirect.startsWith('/') ? redirect : homePath(userStore.role))
  } finally {
    regLoading.value = false
  }
}

function fill(account: (typeof DEMO_ACCOUNTS)[number]) {
  form.username = account.username
  form.password = account.password
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <div class="login-title">
        <el-icon :size="28" color="#409eff"><ShoppingCart /></el-icon>
        <h2>在线商城订单管理系统</h2>
      </div>
      <el-tabs v-model="tab" stretch class="auth-tabs">
        <el-tab-pane label="登录" name="login">
          <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="onSubmit">
            <el-form-item label="用户名" prop="username">
              <el-input v-model="form.username" placeholder="请输入用户名" clearable />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input v-model="form.password" type="password" placeholder="请输入密码" show-password @keyup.enter="onSubmit" />
            </el-form-item>
            <el-button type="primary" class="login-btn" :loading="loading" @click="onSubmit">
              登 录
            </el-button>
          </el-form>
          <el-divider content-position="center">演示账号</el-divider>
          <div class="demo-accounts">
            <el-tag
              v-for="a in DEMO_ACCOUNTS"
              :key="a.username"
              class="demo-tag"
              effect="plain"
              @click="fill(a)"
            >
              {{ a.label }}
            </el-tag>
          </div>
        </el-tab-pane>
        <el-tab-pane label="注册" name="register">
          <el-form ref="regFormRef" :model="regForm" :rules="regRules" label-position="top" @submit.prevent="onRegister">
            <el-form-item label="用户名" prop="username">
              <el-input v-model="regForm.username" placeholder="4-32 位字母、数字或下划线" clearable />
            </el-form-item>
            <el-form-item label="昵称（选填）" prop="nickname">
              <el-input v-model="regForm.nickname" placeholder="默认为用户名" clearable />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input v-model="regForm.password" type="password" placeholder="6-32 位密码" show-password />
            </el-form-item>
            <el-form-item label="确认密码" prop="confirm">
              <el-input v-model="regForm.confirm" type="password" placeholder="再次输入密码" show-password @keyup.enter="onRegister" />
            </el-form-item>
            <el-button type="primary" class="login-btn" :loading="regLoading" @click="onRegister">
              注册并登录
            </el-button>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.login-page {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #e3f2fd 0%, #f5f7fa 100%);
}
.login-card {
  width: 400px;
  border-radius: 8px;
}
.login-title {
  display: flex;
  align-items: center;
  gap: 10px;
  justify-content: center;
  margin-bottom: 20px;
}
.login-title h2 {
  margin: 0;
  font-size: 20px;
}
.login-btn {
  width: 100%;
  margin-top: 4px;
}
.auth-tabs :deep(.el-tabs__header) {
  margin-bottom: 18px;
}
.demo-accounts {
  display: flex;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
}
.demo-tag {
  cursor: pointer;
}
</style>
