<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { orderApi } from '../api'
import type { Order } from '../types'
import { fmtMoney, fmtTime, ORDER_STATUS } from '../utils/format'
import StatusTag from '../components/StatusTag.vue'

const router = useRouter()
const loading = ref(false)
const rows = ref<Order[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, status: '' })

const STATUS_OPTIONS = Object.entries(ORDER_STATUS).map(([value, meta]) => ({ value, label: meta.label }))

async function load() {
  loading.value = true
  try {
    const data = await orderApi.page({ ...query, status: query.status || undefined })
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

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="search">
        <el-option v-for="o in STATUS_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button @click="search">刷新</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" row-key="orderNo">
      <el-table-column label="订单号" min-width="200">
        <template #default="{ row }">
          <el-link type="primary" @click="router.push(`/orders/${row.orderNo}`)">{{ row.orderNo }}</el-link>
          <div class="text-secondary">{{ fmtTime(row.createdAt) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="商品" min-width="260">
        <template #default="{ row }">
          <div v-for="(item, idx) in row.items.slice(0, 2)" :key="idx" class="order-item-line">
            {{ item.productName }} x {{ item.quantity }}
          </div>
          <div v-if="row.items.length > 2" class="text-secondary">等 {{ row.itemCount }} 件商品</div>
        </template>
      </el-table-column>
      <el-table-column label="实付金额" width="120" align="center">
        <template #default="{ row }">
          <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.payAmount) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="110" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="130" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="router.push(`/orders/${row.orderNo}`)">查看详情</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无订单">
          <el-button type="primary" @click="router.push('/products')">去下单</el-button>
        </el-empty>
      </template>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        layout="total, prev, pager, next"
        background
        @change="load"
      />
    </div>
  </div>
</template>

<style scoped>
.order-item-line {
  font-size: 13px;
  color: #303133;
  line-height: 1.6;
}
</style>
