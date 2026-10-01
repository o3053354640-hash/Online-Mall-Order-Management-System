<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { afterSaleApi } from '../api'
import type { AfterSale } from '../types'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, fmtMoney, fmtTime } from '../utils/format'
import StatusTag from '../components/StatusTag.vue'

const router = useRouter()
const loading = ref(false)
const rows = ref<AfterSale[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, status: '' })

const STATUS_OPTIONS = Object.entries(AFTER_SALE_STATUS).map(([value, meta]) => ({ value, label: meta.label }))

const returnTracking = ref<Record<string, string>>({})

async function load() {
  loading.value = true
  try {
    const data = await afterSaleApi.page({ ...query, status: query.status || undefined })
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

async function onCancel(asNo: string) {
  await ElMessageBox.confirm('确定撤销该售后申请吗？', '撤销确认', { type: 'warning' })
  await afterSaleApi.cancel(asNo)
  ElMessage.success('已撤销')
  load()
}

async function onReturnShip(row: AfterSale) {
  const trackingNo = returnTracking.value[row.asNo]?.trim()
  if (!trackingNo) {
    ElMessage.warning('请填写退回运单号')
    return
  }
  await afterSaleApi.returnShip(row.asNo, trackingNo)
  ElMessage.success('已提交退回物流信息')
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

    <el-table :data="rows" v-loading="loading" row-key="asNo">
      <el-table-column label="售后单号" min-width="180">
        <template #default="{ row }">
          <div>{{ row.asNo }}</div>
          <div class="text-secondary">{{ fmtTime(row.createdAt) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="关联订单" min-width="170">
        <template #default="{ row }">
          <el-link type="primary" @click="router.push(`/orders/${row.orderNo}`)">{{ row.orderNo }}</el-link>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="110" align="center">
        <template #default="{ row }">{{ AFTER_SALE_TYPE[row.type] || row.type }}</template>
      </el-table-column>
      <el-table-column label="退款金额" width="110" align="center">
        <template #default="{ row }">
          <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.amount) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="原因" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.reason }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" kind="aftersale" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" align="center">
        <template #default="{ row }">
          <template v-if="row.status === 'PENDING'">
            <el-button link type="danger" @click="onCancel(row.asNo)">撤销申请</el-button>
          </template>
          <template v-if="row.status === 'APPROVED' && row.type === 'RETURN_REFUND'">
            <div class="return-ship">
              <el-input
                v-model="returnTracking[row.asNo]"
                placeholder="退回运单号"
                size="small"
                style="width: 130px"
              />
              <el-button link type="primary" @click="onReturnShip(row)">提交</el-button>
            </div>
          </template>
          <span v-if="row.status === 'REJECTED'" class="text-secondary">{{ row.auditRemark || '已驳回' }}</span>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无售后记录" />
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
.return-ship {
  display: flex;
  align-items: center;
  gap: 6px;
  justify-content: center;
}
</style>
