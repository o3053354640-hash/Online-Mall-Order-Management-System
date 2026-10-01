<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { afterSaleApi } from '../../api'
import type { AfterSale } from '../../types'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, fmtMoney, fmtTime } from '../../utils/format'
import StatusTag from '../../components/StatusTag.vue'

const router = useRouter()
const loading = ref(false)
const rows = ref<AfterSale[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, status: '' })

const STATUS_OPTIONS = Object.entries(AFTER_SALE_STATUS).map(([value, meta]) => ({ value, label: meta.label }))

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

const auditVisible = ref(false)
const auditing = ref(false)
const currentAsNo = ref('')
const auditForm = reactive({ approve: true, remark: '' })

function openAudit(row: AfterSale, approve: boolean) {
  currentAsNo.value = row.asNo
  auditForm.approve = approve
  auditForm.remark = ''
  auditVisible.value = true
}

async function doAudit() {
  if (!auditForm.approve && !auditForm.remark.trim()) {
    ElMessage.warning('驳回时必须填写审核说明')
    return
  }
  auditing.value = true
  try {
    await afterSaleApi.audit(currentAsNo.value, auditForm.approve, auditForm.remark.trim() || undefined)
    ElMessage.success(auditForm.approve ? '已通过' : '已驳回')
    auditVisible.value = false
    load()
  } finally {
    auditing.value = false
  }
}

async function onReturnConfirm(row: AfterSale) {
  await ElMessageBox.confirm('确认已收到退货？系统将执行退款。', '确认收货退款', { type: 'warning' })
  await afterSaleApi.returnConfirm(row.asNo)
  ElMessage.success('已完成退款')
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
      <el-button type="primary" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" row-key="asNo">
      <el-table-column label="售后单号" min-width="180">
        <template #default="{ row }">
          <div>{{ row.asNo }}</div>
          <div class="text-secondary">{{ fmtTime(row.createdAt) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="关联订单" min-width="175">
        <template #default="{ row }">
          <el-link type="primary" @click="router.push(`/orders/${row.orderNo}`)">{{ row.orderNo }}</el-link>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="105" align="center">
        <template #default="{ row }">{{ AFTER_SALE_TYPE[row.type] || row.type }}</template>
      </el-table-column>
      <el-table-column label="退款金额" width="110" align="center">
        <template #default="{ row }">
          <span class="amount" style="color: #f56c6c">{{ fmtMoney(row.amount) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="原因" min-width="150" show-overflow-tooltip prop="reason" />
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <StatusTag :status="row.status" kind="aftersale" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="190" align="center" fixed="right">
        <template #default="{ row }">
          <template v-if="row.status === 'PENDING'">
            <el-button link type="success" @click="openAudit(row, true)">通过</el-button>
            <el-button link type="danger" @click="openAudit(row, false)">驳回</el-button>
          </template>
          <el-button v-if="row.status === 'RETURNING'" link type="warning" @click="onReturnConfirm(row)">
            确认收货退款
          </el-button>
          <span v-if="row.status === 'REJECTED'" class="text-secondary">{{ row.auditRemark || '-' }}</span>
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

    <el-dialog v-model="auditVisible" :title="auditForm.approve ? '审核通过' : '驳回申请'" width="480px">
      <el-form label-width="90px">
        <el-form-item :label="auditForm.approve ? '审核说明' : '驳回原因'" :required="!auditForm.approve">
          <el-input v-model="auditForm.remark" type="textarea" :rows="3" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="auditVisible = false">取消</el-button>
        <el-button :type="auditForm.approve ? 'success' : 'danger'" :loading="auditing" @click="doAudit">
          {{ auditForm.approve ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>
