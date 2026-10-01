<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { afterSaleApi, logisticsApi, orderApi } from '../api'
import http from '../api/http'
import type { LogisticsCompany, LogisticsTrace, Order, Shipment } from '../types'
import { fmtMoney, fmtSpec, fmtTime, ORDER_STEPS } from '../utils/format'
import StatusTag from '../components/StatusTag.vue'
import { useUserStore } from '../stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const orderNo = String(route.params.orderNo)

const loading = ref(false)
const order = ref<Order | null>(null)
const acting = ref(false)

/** 物流弹窗 */
const logisticsVisible = ref(false)
const shipment = ref<Shipment | null>(null)
const traces = ref<LogisticsTrace[]>([])

/** 发货弹窗（商家） */
const shipVisible = ref(false)
const shipForm = reactive({ companyCode: '', trackingNo: '' })
const companies = ref<LogisticsCompany[]>([])

/** 售后申请弹窗（用户） */
const afterSaleVisible = ref(false)
const afterSaleForm = reactive({
  type: 'REFUND',
  reason: '',
  description: '',
  voucherImages: '',
  amount: 0,
})

const stepActive = computed(() => {
  if (!order.value) return 0
  const s = order.value.status
  if (s === 'CANCELLED') return 0
  if (s === 'AFTER_SALE') return Math.max(0, ORDER_STEPS.indexOf((order.value.preStatus as (typeof ORDER_STEPS)[number]) || 'PENDING_PAYMENT'))
  const idx = ORDER_STEPS.indexOf(s as (typeof ORDER_STEPS)[number])
  return idx < 0 ? 0 : idx
})

const showSteps = computed(() => order.value && !['CANCELLED'].includes(order.value.status))

const addressLines = computed(() => {
  const snap = order.value?.addressSnapshot
  if (!snap) return []
  return [
    `${snap.receiver || ''}  ${snap.phone || ''}`,
    `${snap.province || ''}${snap.city || ''}${snap.district || ''}${snap.detail || ''}`,
  ]
})

async function load() {
  loading.value = true
  try {
    order.value = await orderApi.detail(orderNo)
    afterSaleForm.amount = order.value.payAmount
  } finally {
    loading.value = false
  }
}

async function openLogistics() {
  const data = await orderApi.logistics(orderNo)
  shipment.value = data.shipment
  traces.value = data.traces
  logisticsVisible.value = true
}

async function onCancel() {
  const { value } = await ElMessageBox.prompt('请输入取消原因', '取消订单', {
    confirmButtonText: '确认取消',
    cancelButtonText: '再想想',
    inputPlaceholder: '选填',
  })
  acting.value = true
  try {
    await orderApi.cancel(orderNo, value || undefined)
    ElMessage.success('订单已取消')
    load()
  } finally {
    acting.value = false
  }
}

async function onConfirmReceipt() {
  await ElMessageBox.confirm('确认已收到货物吗？', '确认收货', { type: 'warning' })
  acting.value = true
  try {
    await orderApi.confirmReceipt(orderNo)
    ElMessage.success('已确认收货')
    load()
  } finally {
    acting.value = false
  }
}

async function onAccept() {
  acting.value = true
  try {
    await orderApi.accept(orderNo)
    ElMessage.success('已接单')
    load()
  } finally {
    acting.value = false
  }
}

async function openShip() {
  if (companies.value.length === 0) {
    companies.value = await logisticsApi.companies()
  }
  shipForm.companyCode = companies.value[0]?.code || ''
  shipForm.trackingNo = ''
  shipVisible.value = true
}

async function doShip() {
  if (!shipForm.companyCode || !shipForm.trackingNo.trim()) {
    ElMessage.warning('请选择物流公司并填写运单号')
    return
  }
  acting.value = true
  try {
    await orderApi.ship(orderNo, shipForm.companyCode, shipForm.trackingNo.trim())
    ElMessage.success('已发货')
    shipVisible.value = false
    load()
  } finally {
    acting.value = false
  }
}

function openAfterSale() {
  const unshipped = order.value ? ['PAID', 'PENDING_SHIPMENT'].includes(order.value.status) : false
  afterSaleForm.type = unshipped ? 'REFUND' : 'RETURN_REFUND'
  afterSaleForm.reason = ''
  afterSaleForm.description = ''
  afterSaleForm.voucherImages = ''
  afterSaleForm.amount = order.value?.payAmount || 0
  afterSaleVisible.value = true
}

const voucherList = computed(() =>
  afterSaleForm.voucherImages ? afterSaleForm.voucherImages.split(',').filter(Boolean) : [],
)

async function uploadVoucher(options: { file: File; onSuccess: (...args: any[]) => void; onError: (...args: any[]) => void }) {
  try {
    const fd = new FormData()
    fd.append('file', options.file)
    const data = await http.post<{ url: string }>('/files/upload', fd)
    afterSaleForm.voucherImages = voucherList.value.concat(data.url).join(',')
    ElMessage.success('凭证上传成功')
    options.onSuccess(data)
  } catch (e) {
    options.onError(e as Error)
  }
}

async function submitAfterSale() {
  if (!afterSaleForm.reason.trim()) {
    ElMessage.warning('请填写售后原因')
    return
  }
  acting.value = true
  try {
    await afterSaleApi.apply(orderNo, {
      type: afterSaleForm.type,
      reason: afterSaleForm.reason.trim(),
      description: afterSaleForm.description || undefined,
      voucherImages: afterSaleForm.voucherImages || undefined,
      amount: afterSaleForm.amount,
    })
    ElMessage.success('售后申请已提交，等待商家审核')
    afterSaleVisible.value = false
    router.push('/after-sales')
  } finally {
    acting.value = false
  }
}

const isUser = computed(() => userStore.role === 'USER')
const isMerchant = computed(() => userStore.role === 'MERCHANT')
const canApplyAfterSale = computed(() => {
  const s = order.value?.status
  return isUser.value && !!s && ['PAID', 'PENDING_SHIPMENT', 'SHIPPED', 'RECEIVED'].includes(s)
})
const afterSaleUnshipped = computed(() =>
  order.value ? ['PAID', 'PENDING_SHIPMENT'].includes(order.value.status) : false,
)

onMounted(load)
</script>

<template>
  <div v-loading="loading">
    <div v-if="order" class="page-card block">
      <div class="order-head">
        <div>
          <h2 class="order-no">订单 {{ order.orderNo }}</h2>
          <div class="text-secondary">下单时间：{{ fmtTime(order.createdAt) }}</div>
        </div>
        <StatusTag :status="order.status" />
      </div>
      <el-steps v-if="showSteps" :active="stepActive" align-center finish-status="success" style="margin-top: 20px">
        <el-step title="待支付" />
        <el-step title="已支付" />
        <el-step title="已发货" />
        <el-step title="已收货" />
        <el-step title="已完成" />
      </el-steps>
      <el-alert
        v-if="order.status === 'CANCELLED' && order.cancelReason"
        :title="`取消原因：${order.cancelReason}`"
        type="info"
        :closable="false"
        style="margin-top: 16px"
      />
      <div class="order-actions">
        <template v-if="isUser">
          <el-button v-if="order.status === 'PENDING_PAYMENT'" type="primary" @click="router.push(`/pay/${order.orderNo}`)">
            去支付
          </el-button>
          <el-button v-if="order.status === 'PENDING_PAYMENT'" :loading="acting" @click="onCancel">取消订单</el-button>
          <el-button v-if="order.status === 'SHIPPED'" type="success" :loading="acting" @click="onConfirmReceipt">
            确认收货
          </el-button>
          <el-button v-if="canApplyAfterSale" type="warning" plain @click="openAfterSale">申请售后</el-button>
        </template>
        <template v-if="isMerchant">
          <el-button v-if="order.status === 'PAID'" type="primary" :loading="acting" @click="onAccept">接单</el-button>
          <el-button v-if="['PAID', 'PENDING_SHIPMENT'].includes(order.status)" type="primary" @click="openShip">
            发货
          </el-button>
        </template>
        <el-button v-if="['SHIPPED', 'RECEIVED', 'COMPLETED'].includes(order.status)" @click="openLogistics">
          查看物流
        </el-button>
      </div>
    </div>

    <template v-if="order">
      <div class="page-card block">
        <h3 class="block-title">商品明细</h3>
        <el-table :data="order.items">
          <el-table-column label="商品" min-width="300">
            <template #default="{ row }">
              <div class="item-product">
                <el-image :src="row.image" fit="cover" class="item-img" />
                <div>
                  <div>{{ row.productName }}</div>
                  <div class="text-secondary">{{ fmtSpec(row.skuSpec) || '默认规格' }}</div>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="单价" width="120" align="center">
            <template #default="{ row }">{{ fmtMoney(row.price) }}</template>
          </el-table-column>
          <el-table-column label="数量" width="90" align="center">
            <template #default="{ row }">x {{ row.quantity }}</template>
          </el-table-column>
          <el-table-column label="小计" width="120" align="center">
            <template #default="{ row }">
              <span class="amount">{{ fmtMoney(row.price * row.quantity) }}</span>
            </template>
          </el-table-column>
        </el-table>
        <div class="amount-summary">
          <div>商品总额：<span class="amount">{{ fmtMoney(order.totalAmount) }}</span></div>
          <div>优惠金额：<span class="amount" style="color: #67c23a">-{{ fmtMoney(order.discountAmount) }}</span></div>
          <div>运费：<span class="amount">{{ fmtMoney(order.freightAmount) }}</span></div>
          <div class="pay-line">实付：<span class="amount pay-amount">{{ fmtMoney(order.payAmount) }}</span></div>
          <div v-if="order.refundAmount > 0" class="pay-line">已退款：<span class="amount" style="color: #e6a23c">{{ fmtMoney(order.refundAmount) }}</span></div>
        </div>
      </div>

      <div class="two-col">
        <div class="page-card block">
          <h3 class="block-title">收货信息</h3>
          <div v-for="(line, i) in addressLines" :key="i" class="addr-line">{{ line }}</div>
          <div v-if="order.remark" class="text-secondary" style="margin-top: 8px">买家备注：{{ order.remark }}</div>
          <div v-if="order.promotionDesc" class="text-secondary" style="margin-top: 8px">优惠说明：{{ order.promotionDesc }}</div>
        </div>
        <div class="page-card block">
          <h3 class="block-title">流转记录</h3>
          <el-timeline style="padding-left: 4px">
            <el-timeline-item
              v-for="(log, i) in [...(order.statusLogs || [])].reverse()"
              :key="i"
              :timestamp="fmtTime(log.createdAt)"
            >
              {{ log.remark }} <span class="text-secondary">（操作人：{{ log.operatorName }}）</span>
            </el-timeline-item>
          </el-timeline>
        </div>
      </div>
    </template>

    <el-dialog v-model="logisticsVisible" title="物流信息" width="520px">
      <template v-if="shipment">
        <div class="ship-head">
          <div>{{ shipment.companyName }}</div>
          <div class="text-secondary">运单号：{{ shipment.trackingNo }}</div>
          <div class="text-secondary">发货时间：{{ fmtTime(shipment.shippedAt) }}</div>
        </div>
        <el-timeline style="margin-top: 16px">
          <el-timeline-item v-for="(t, i) in traces" :key="i" :timestamp="t.time">
            {{ t.content }}
          </el-timeline-item>
        </el-timeline>
      </template>
      <el-empty v-else description="暂无物流信息" />
    </el-dialog>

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
        <el-button type="primary" :loading="acting" @click="doShip">确认发货</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="afterSaleVisible" title="申请售后" width="560px">
      <el-form label-width="90px">
        <el-form-item label="售后类型">
          <el-radio-group v-model="afterSaleForm.type">
            <el-radio-button value="REFUND" :disabled="!afterSaleUnshipped">仅退款</el-radio-button>
            <el-radio-button value="RETURN_REFUND" :disabled="afterSaleUnshipped">退货退款</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="退款金额">
          <el-input-number v-model="afterSaleForm.amount" :min="0.01" :max="order?.payAmount || 0" :precision="2" />
          <span class="text-secondary" style="margin-left: 10px">最多 {{ fmtMoney(order?.payAmount) }}</span>
        </el-form-item>
        <el-form-item label="售后原因" required>
          <el-input v-model="afterSaleForm.reason" placeholder="请填写申请原因" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="补充说明">
          <el-input v-model="afterSaleForm.description" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="凭证图片">
          <div>
            <el-upload :http-request="uploadVoucher" :show-file-list="false" accept="image/*" multiple>
              <el-button size="small">上传凭证</el-button>
            </el-upload>
            <div v-if="voucherList.length" style="margin-top: 8px; display: flex; gap: 8px; flex-wrap: wrap">
              <el-image
                v-for="u in voucherList"
                :key="u"
                :src="u"
                fit="cover"
                style="width: 64px; height: 64px; border-radius: 4px"
                :preview-src-list="voucherList"
              />
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="afterSaleVisible = false">取消</el-button>
        <el-button type="primary" :loading="acting" @click="submitAfterSale">提交申请</el-button>
      </template>
    </el-dialog>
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
.order-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}
.order-no {
  margin: 0 0 6px;
}
.order-actions {
  display: flex;
  gap: 10px;
  margin-top: 20px;
}
.item-product {
  display: flex;
  gap: 12px;
  align-items: center;
}
.item-img {
  width: 56px;
  height: 56px;
  border-radius: 4px;
}
.amount-summary {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: flex-end;
}
.pay-line {
  font-size: 15px;
}
.pay-amount {
  color: #f56c6c;
  font-size: 20px;
}
.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
.addr-line {
  line-height: 1.8;
  font-size: 14px;
}
.ship-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 14px;
}
</style>
