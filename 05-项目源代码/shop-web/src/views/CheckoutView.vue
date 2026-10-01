<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { addressApi, orderApi } from '../api'
import type { Address } from '../types'
import { fmtMoney, fmtSpec } from '../utils/format'
import { useCartStore } from '../stores/cart'

const router = useRouter()
const cartStore = useCartStore()

const loading = ref(false)
const submitting = ref(false)
const addresses = ref<Address[]>([])
const addressId = ref<number | undefined>()
const remark = ref('')

const items = computed(() => cartStore.selectedItems)
const total = computed(() => cartStore.selectedTotal)

async function load() {
  loading.value = true
  try {
    await cartStore.fetch()
    addresses.value = await addressApi.list()
    addressId.value = addresses.value.find((a) => a.isDefault === 1)?.id || addresses.value[0]?.id
    if (items.value.length === 0) {
      ElMessage.warning('没有待结算的商品，请先勾选购物车商品')
      router.push('/cart')
    }
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!addressId.value) {
    ElMessage.warning('请选择收货地址')
    return
  }
  submitting.value = true
  try {
    const order = await orderApi.create({
      addressId: addressId.value,
      remark: remark.value || undefined,
      requestId: crypto.randomUUID(),
    })
    ElMessage.success('订单创建成功，请完成支付')
    router.push(`/pay/${order.orderNo}`)
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading">
    <div class="page-card block">
      <h3 class="block-title">收货地址</h3>
      <el-radio-group v-model="addressId" class="address-group">
        <el-radio v-for="a in addresses" :key="a.id" :value="a.id" class="address-item" border>
          <span class="addr-receiver">{{ a.receiver }} {{ a.phone }}</span>
          <span class="text-secondary">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</span>
          <el-tag v-if="a.isDefault === 1" size="small" type="primary" style="margin-left: 6px">默认</el-tag>
        </el-radio>
      </el-radio-group>
      <el-empty v-if="addresses.length === 0" description="还没有收货地址">
        <el-button type="primary" @click="router.push('/addresses')">去添加地址</el-button>
      </el-empty>
    </div>

    <div class="page-card block">
      <h3 class="block-title">商品清单</h3>
      <el-table :data="items">
        <el-table-column label="商品" min-width="320">
          <template #default="{ row }">
            <div class="checkout-product">
              <el-image :src="row.skuImage || row.productImage" fit="cover" class="checkout-img" />
              <div>
                <div>{{ row.productName }}</div>
                <div class="text-secondary">{{ fmtSpec(row.specJson) || '默认规格' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="单价" width="120" align="center">
          <template #default="{ row }">{{ fmtMoney(row.price) }}</template>
        </el-table-column>
        <el-table-column label="数量" width="100" align="center">
          <template #default="{ row }">x {{ row.quantity }}</template>
        </el-table-column>
        <el-table-column label="小计" width="120" align="center">
          <template #default="{ row }">
            <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.subtotal) }}</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="page-card block">
      <h3 class="block-title">订单备注</h3>
      <el-input v-model="remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="选填，给商家留言" />
    </div>

    <div class="page-card checkout-footer">
      <div>
        <span class="text-secondary">应付总额：</span>
        <span class="amount pay-amount">{{ fmtMoney(total) }}</span>
      </div>
      <el-button type="primary" size="large" :loading="submitting" :disabled="addresses.length === 0" @click="submit">
        提交订单
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.block {
  margin-bottom: 16px;
}
.block-title {
  margin: 0 0 14px;
  font-size: 15px;
}
.address-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
  align-items: stretch;
}
.address-item {
  margin-right: 0;
  height: auto;
  padding: 10px 12px;
}
.addr-receiver {
  font-weight: 600;
  margin-right: 10px;
}
.checkout-product {
  display: flex;
  gap: 12px;
  align-items: center;
}
.checkout-img {
  width: 56px;
  height: 56px;
  border-radius: 4px;
}
.checkout-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 24px;
}
.pay-amount {
  color: #f56c6c;
  font-size: 24px;
}
</style>
