<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { orderApi, payApi } from '../api'
import type { Order } from '../types'
import { fmtMoney } from '../utils/format'

const route = useRoute()
const router = useRouter()
const orderNo = String(route.params.orderNo)

const loading = ref(false)
const paying = ref(false)
const order = ref<Order | null>(null)
const channel = ref('MOCK_WECHAT')

async function load() {
  loading.value = true
  try {
    order.value = await orderApi.detail(orderNo)
    if (order.value.status !== 'PENDING_PAYMENT') {
      ElMessage.info('订单已处理，正在跳转订单详情')
      router.replace(`/orders/${orderNo}`)
    }
  } finally {
    loading.value = false
  }
}

/** 模拟收银台：创建支付单 -> 拿到签名回调参数 -> 原样回调 -> 查询结果 */
async function doPay(result: 'SUCCESS' | 'FAIL') {
  paying.value = true
  try {
    const pay = await payApi.create(orderNo, channel.value)
    const callbackParams = await payApi.mockCashier(pay.payNo, result)
    await payApi.callback(callbackParams)
    const final = await payApi.query(pay.payNo)
    if (final.status === 'SUCCESS') {
      ElMessage.success('支付成功')
    } else {
      ElMessage.error(`支付失败：${final.failReason || '未知原因'}`)
    }
    router.replace(`/orders/${orderNo}`)
  } finally {
    paying.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page-card cashier" v-loading="loading">
    <template v-if="order">
      <el-icon :size="48" color="#409eff"><Wallet /></el-icon>
      <h2>模拟收银台</h2>
      <div class="text-secondary">订单号：{{ order.orderNo }}</div>
      <div class="amount pay-amount">{{ fmtMoney(order.payAmount) }}</div>
      <el-radio-group v-model="channel" class="channel-group">
        <el-radio-button value="MOCK_WECHAT">微信支付（模拟）</el-radio-button>
        <el-radio-button value="MOCK_ALIPAY">支付宝支付（模拟）</el-radio-button>
      </el-radio-group>
      <div class="pay-actions">
        <el-button type="success" size="large" :loading="paying" @click="doPay('SUCCESS')">模拟支付成功</el-button>
        <el-button type="danger" size="large" :loading="paying" @click="doPay('FAIL')">模拟支付失败</el-button>
        <el-button size="large" :disabled="paying" @click="router.push(`/orders/${orderNo}`)">暂不支付</el-button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.cashier {
  max-width: 560px;
  margin: 40px auto;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}
.cashier h2 {
  margin: 0;
}
.pay-amount {
  font-size: 34px;
  color: #f56c6c;
}
.channel-group {
  margin-top: 8px;
}
.pay-actions {
  display: flex;
  gap: 12px;
  margin-top: 16px;
}
</style>
