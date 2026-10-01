<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { logisticsApi, orderApi } from '../../api'
import type { LogisticsCompany, Order } from '../../types'
import { fmtMoney, fmtTime, ORDER_STATUS } from '../../utils/format'
import StatusTag from '../../components/StatusTag.vue'

const router = useRouter()
const loading = ref(false)
const rows = ref<Order[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, status: '', orderNo: '' })

const STATUS_OPTIONS = Object.entries(ORDER_STATUS).map(([value, meta]) => ({ value, label: meta.label }))

async function load() {
  loading.value = true
  try {
    const data = await orderApi.page({
      ...query,
      status: query.status || undefined,
      orderNo: query.orderNo || undefined,
    })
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

async function onAccept(row: Order) {
  await orderApi.accept(row.orderNo)
  ElMessage.success('已接单')
  load()
}

const shipVisible = ref(false)
const shipping = ref(false)
const shipOrderNo = ref('')
const shipForm = reactive({ companyCode: '', trackingNo: '' })
const companies = ref<LogisticsCompany[]>([])

async function openShip(row: Order) {
  if (companies.value.length === 0) {
    companies.value = await logisticsApi.companies()
  }
  shipOrderNo.value = row.orderNo
  shipForm.companyCode = companies.value[0]?.code || ''
  shipForm.trackingNo = ''
  shipVisible.value = true
}

async function doShip() {
  if (!shipForm.companyCode || !shipForm.trackingNo.trim()) {
    ElMessage.warning('请选择物流公司并填写运单号')
    return
  }
  shipping.value = true
  try {
    await orderApi.ship(shipOrderNo.value, shipForm.companyCode, shipForm.trackingNo.trim())
    ElMessage.success('已发货')
    shipVisible.value = false
    load()
  } finally {
    shipping.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.orderNo" placeholder="订单号" clearable style="width: 220px" @keyup.enter="search" @clear="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="search">
        <el-option v-for="o in STATUS_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" row-key="orderNo">
      <el-table-column label="订单号" min-width="190">
        <template #default="{ row }">
          <el-link type="primary" @click="router.push(`/orders/${row.orderNo}`)">{{ row.orderNo }}</el-link>
          <div class="text-secondary">{{ fmtTime(row.createdAt) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="商品" min-width="240">
        <template #default="{ row }">
          <div v-for="(item, idx) in row.items.slice(0, 2)" :key="idx" style="font-size: 13px; line-height: 1.6">
            {{ item.productName }} x {{ item.quantity }}
          </div>
          <div v-if="row.items.length > 2" class="text-secondary">等 {{ row.itemCount }} 件商品</div>
        </template>
      </el-table-column>
      <el-table-column label="实付金额" width="115" align="center">
        <template #default="{ row }">
          <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.payAmount) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170" align="center" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PAID'" link type="primary" @click="onAccept(row)">接单</el-button>
          <el-button v-if="['PAID', 'PENDING_SHIPMENT'].includes(row.status)" link type="success" @click="openShip(row)">
            发货
          </el-button>
          <el-button link @click="router.push(`/orders/${row.orderNo}`)">详情</el-button>
        </template>
      </el-table-column>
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

    <el-dialog v-model="shipVisible" title="订单发货" width="480px">
      <el-form label-width="90px">
        <el-form-item label="物流公司">
          <el-select v-model="shipForm.companyCode" style="width: 100%">
            <el-option v-for="c in companies" :key="c.code" :label="c.name" :value="c.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="运单号">
          <el-input v-model="shipForm.trackingNo" placeholder="请输入运单号" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shipVisible = false">取消</el-button>
        <el-button type="primary" :loading="shipping" @click="doShip">确认发货</el-button>
      </template>
    </el-dialog>
  </div>
</template>
