<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { cartApi, productApi } from '../api'
import type { Product } from '../types'
import { fmtMoney } from '../utils/format'
import { useCartStore } from '../stores/cart'

const route = useRoute()
const router = useRouter()
const cartStore = useCartStore()

const loading = ref(false)
const product = ref<Product | null>(null)
const quantity = ref(1)
const selected = ref<Record<string, string>>({})
const adding = ref(false)

interface SpecGroup {
  key: string
  values: string[]
}

const specGroups = computed<SpecGroup[]>(() => {
  if (!product.value) return []
  const map = new Map<string, Set<string>>()
  for (const sku of product.value.skus) {
    try {
      const obj = JSON.parse(sku.specJson) as Record<string, string>
      for (const [k, v] of Object.entries(obj)) {
        if (!map.has(k)) map.set(k, new Set())
        map.get(k)!.add(v)
      }
    } catch {
      /* 无规格 SKU */
    }
  }
  return Array.from(map.entries()).map(([key, values]) => ({ key, values: Array.from(values) }))
})

/** 当前选中规格对应的 SKU */
const matchedSku = computed(() => {
  if (!product.value) return null
  return (
    product.value.skus.find((sku) => {
      try {
        const obj = JSON.parse(sku.specJson) as Record<string, string>
        return Object.entries(selected.value).every(([k, v]) => obj[k] === v)
      } catch {
        return Object.keys(selected.value).length === 0
      }
    }) || null
  )
})

const specReady = computed(() => specGroups.value.every((g) => selected.value[g.key]))

async function load() {
  loading.value = true
  try {
    product.value = await productApi.detail(Number(route.params.id))
  } finally {
    loading.value = false
  }
}

function pick(group: SpecGroup, value: string) {
  selected.value = { ...selected.value, [group.key]: value }
  quantity.value = 1
}

async function addToCart() {
  if (!matchedSku.value) {
    ElMessage.warning('请先选择商品规格')
    return
  }
  adding.value = true
  try {
    await cartApi.add(matchedSku.value.id, quantity.value)
    await cartStore.fetch()
    ElMessage.success('已加入购物车')
  } finally {
    adding.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page-card detail-wrap">
    <template v-if="product">
      <el-image :src="product.mainImage" fit="cover" class="detail-img">
        <template #error>
          <div class="img-placeholder">暂无图片</div>
        </template>
      </el-image>

      <div class="detail-info">
        <h2 class="detail-name">{{ product.name }}</h2>
        <div class="text-secondary">{{ product.subtitle }}</div>

        <div v-for="g in specGroups" :key="g.key" class="spec-row">
          <span class="spec-label">{{ g.key }}</span>
          <div class="spec-values">
            <button
              v-for="v in g.values"
              :key="v"
              class="spec-btn"
              :class="{ active: selected[g.key] === v }"
              @click="pick(g, v)"
            >
              {{ v }}
            </button>
          </div>
        </div>

        <div class="spec-row">
          <span class="spec-label">数量</span>
          <el-input-number v-model="quantity" :min="1" :max="matchedSku?.stock || 1" :disabled="!matchedSku" />
          <span v-if="matchedSku" class="text-secondary" style="margin-left: 10px">
            库存 {{ matchedSku.stock }} 件
          </span>
        </div>

        <div class="detail-price amount">
          {{ matchedSku ? fmtMoney(matchedSku.price) : '请选择规格' }}
        </div>

        <div class="detail-actions">
          <el-button type="primary" size="large" :loading="adding" :disabled="!specReady" @click="addToCart">
            加入购物车
          </el-button>
          <el-button size="large" @click="router.push('/cart')">去购物车结算</el-button>
        </div>

        <el-divider />
        <div class="detail-desc">
          <h4>商品详情</h4>
          <p class="text-secondary">{{ product.detail || '暂无详情' }}</p>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.detail-wrap {
  display: flex;
  gap: 24px;
  min-height: 400px;
}
.detail-img {
  width: 360px;
  height: 360px;
  flex-shrink: 0;
  border-radius: 6px;
}
.img-placeholder {
  width: 360px;
  height: 360px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f7fa;
  color: #909399;
}
.detail-info {
  flex: 1;
}
.detail-name {
  margin: 0 0 6px;
}
.spec-row {
  display: flex;
  align-items: center;
  margin-top: 16px;
  gap: 12px;
}
.spec-label {
  width: 40px;
  color: #606266;
  font-size: 14px;
  flex-shrink: 0;
}
.spec-values {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.spec-btn {
  border: 1px solid #dcdfe6;
  background: #fff;
  border-radius: 4px;
  padding: 6px 14px;
  cursor: pointer;
  font-size: 13px;
  color: #303133;
}
.spec-btn:hover {
  border-color: #409eff;
  color: #409eff;
}
.spec-btn.active {
  border-color: #409eff;
  background: #ecf5ff;
  color: #409eff;
}
.detail-price {
  margin-top: 20px;
  font-size: 26px;
  color: #f56c6c;
}
.detail-actions {
  margin-top: 20px;
  display: flex;
  gap: 12px;
}
.detail-desc h4 {
  margin: 0 0 8px;
}
</style>
