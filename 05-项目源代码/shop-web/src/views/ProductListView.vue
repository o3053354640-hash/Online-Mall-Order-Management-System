<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { productApi } from '../api'
import type { Category, Product } from '../types'
import { fmtMoney } from '../utils/format'

const loading = ref(false)
const rows = ref<Product[]>([])
const categories = ref<Category[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 12, name: '', categoryId: undefined as number | undefined })

async function load() {
  loading.value = true
  try {
    const data = await productApi.page({ ...query })
    rows.value = data.records
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function minPrice(p: Product) {
  return Math.min(...p.skus.map((s) => s.price))
}

onMounted(async () => {
  load()
  categories.value = await productApi.categories()
})
</script>

<template>
  <div>
    <div class="page-card toolbar">
      <el-input
        v-model="query.name"
        placeholder="商品名称搜索"
        clearable
        style="width: 220px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-select
        v-model="query.categoryId"
        placeholder="全部分类"
        clearable
        style="width: 160px"
        @change="search"
      >
        <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>

    <div v-loading="loading" class="product-grid">
      <el-card
        v-for="p in rows"
        :key="p.id"
        class="product-card"
        :body-style="{ padding: '0px' }"
        shadow="hover"
        @click="$router.push(`/products/${p.id}`)"
      >
        <el-image :src="p.mainImage" fit="cover" class="product-img">
          <template #error>
            <div class="img-placeholder">暂无图片</div>
          </template>
        </el-image>
        <div class="product-info">
          <div class="product-name">{{ p.name }}</div>
          <div class="text-secondary">{{ p.subtitle }}</div>
          <div class="product-bottom">
            <span class="amount price">{{ fmtMoney(minPrice(p)) }} 起</span>
            <span class="text-secondary">已售 {{ p.salesCount || 0 }}</span>
          </div>
        </div>
      </el-card>
      <el-empty v-if="!loading && rows.length === 0" description="暂无商品" style="width: 100%" />
    </div>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[12, 24, 48]"
        layout="total, sizes, prev, pager, next"
        background
        @change="load"
      />
    </div>
  </div>
</template>

<style scoped>
.product-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 16px;
  min-height: 200px;
}
.product-card {
  cursor: pointer;
  border-radius: 6px;
  overflow: hidden;
}
.product-img {
  width: 100%;
  height: 180px;
  display: block;
}
.img-placeholder {
  height: 180px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f7fa;
  color: #909399;
  font-size: 13px;
}
.product-info {
  padding: 10px 12px 12px;
}
.product-name {
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.product-bottom {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 8px;
}
.price {
  color: #f56c6c;
  font-size: 16px;
}
</style>
