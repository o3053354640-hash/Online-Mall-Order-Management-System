<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cartApi } from '../api'
import type { CartItem } from '../types'
import { fmtMoney, fmtSpec } from '../utils/format'
import { useCartStore } from '../stores/cart'

const router = useRouter()
const cartStore = useCartStore()
const loading = ref(false)

const items = computed(() => cartStore.items)
const allSelected = computed({
  get: () => items.value.length > 0 && items.value.every((i) => i.selected === 1),
  set: async (v: boolean) => {
    for (const item of items.value) {
      if (item.selected === (v ? 1 : 0)) continue
      await cartApi.update(item.id, { selected: v ? 1 : 0 })
    }
    await cartStore.fetch()
  },
})

async function changeQty(item: CartItem, quantity: number) {
  if (quantity > item.availableStock) {
    ElMessage.warning(`库存不足，最多可购 ${item.availableStock} 件`)
    return
  }
  await cartApi.update(item.id, { quantity })
  await cartStore.fetch()
}

async function toggleSelect(item: CartItem, selected: boolean) {
  await cartApi.update(item.id, { selected: selected ? 1 : 0 })
  await cartStore.fetch()
}

async function removeItem(item: CartItem) {
  await ElMessageBox.confirm(`确定从购物车删除「${item.productName}」吗？`, '删除确认', { type: 'warning' })
  await cartApi.remove(item.id)
  await cartStore.fetch()
  ElMessage.success('已删除')
}

function goCheckout() {
  if (cartStore.selectedCount === 0) {
    ElMessage.warning('请先勾选要结算的商品')
    return
  }
  router.push('/checkout')
}

onMounted(async () => {
  loading.value = true
  try {
    await cartStore.fetch()
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="page-card" v-loading="loading">
    <el-table :data="items" row-key="id">
      <el-table-column width="50" align="center">
        <template #header>
          <el-checkbox v-model="allSelected" :indeterminate="cartStore.selectedCount > 0 && !allSelected" />
        </template>
        <template #default="{ row }">
          <el-checkbox
            :model-value="row.selected === 1"
            :disabled="!row.onSale"
            @change="(v: boolean) => toggleSelect(row, v)"
          />
        </template>
      </el-table-column>
      <el-table-column label="商品" min-width="320">
        <template #default="{ row }">
          <div class="cart-product">
            <el-image :src="row.skuImage || row.productImage" fit="cover" class="cart-img" />
            <div>
              <div class="cart-name">{{ row.productName }}</div>
              <div class="text-secondary">{{ fmtSpec(row.specJson) || '默认规格' }}</div>
              <el-tag v-if="!row.onSale" type="danger" size="small" style="margin-top: 4px">已下架</el-tag>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="单价" width="120" align="center">
        <template #default="{ row }">
          <span class="amount">{{ fmtMoney(row.price) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="数量" width="180" align="center">
        <template #default="{ row }">
          <el-input-number
            :model-value="row.quantity"
            :min="1"
            :max="Math.max(row.availableStock, 1)"
            :disabled="!row.onSale"
            size="small"
            @change="(v: number | undefined) => changeQty(row, v || 1)"
          />
        </template>
      </el-table-column>
      <el-table-column label="小计" width="120" align="center">
        <template #default="{ row }">
          <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.subtotal) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="90" align="center">
        <template #default="{ row }">
          <el-button link type="danger" @click="removeItem(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="购物车空空如也">
          <el-button type="primary" @click="router.push('/products')">去逛逛</el-button>
        </el-empty>
      </template>
    </el-table>

    <div class="cart-footer">
      <div class="text-secondary">已选 {{ cartStore.selectedCount }} 件商品</div>
      <div class="cart-total">
        <span>合计：</span>
        <span class="amount total-amount">{{ fmtMoney(cartStore.selectedTotal) }}</span>
        <el-button type="primary" size="large" :disabled="cartStore.selectedCount === 0" @click="goCheckout">
          去结算
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.cart-product {
  display: flex;
  gap: 12px;
  align-items: center;
}
.cart-img {
  width: 64px;
  height: 64px;
  border-radius: 4px;
  flex-shrink: 0;
}
.cart-name {
  font-size: 14px;
  font-weight: 600;
}
.cart-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid #ebeef5;
}
.cart-total {
  display: flex;
  align-items: center;
  gap: 16px;
}
.total-amount {
  color: #f56c6c;
  font-size: 22px;
}
</style>
