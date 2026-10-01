<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import dayjs from 'dayjs'
import { statsApi, type Overview } from '../../api'
import type { CategoryStatRow, DayTrendRow, SkuStatRow } from '../../types'
import { fmtMoney } from '../../utils/format'
import VChart from '../../components/VChart.vue'

const loading = ref(false)
const refreshing = ref(false)

const end = dayjs().format('YYYY-MM-DD')
const start = dayjs().subtract(29, 'day').format('YYYY-MM-DD')
const range = ref<[string, string]>([start, end])

const overview = ref<Overview | null>(null)
const trendRows = ref<DayTrendRow[]>([])
const skuRows = ref<SkuStatRow[]>([])
const categoryRows = ref<CategoryStatRow[]>([])

const cards = computed(() => [
  { title: '净销售额', value: fmtMoney(overview.value?.netSalesAmount), color: '#409eff' },
  { title: '订单量', value: overview.value?.orderCnt ?? '-', color: '#67c23a' },
  { title: '客单价', value: fmtMoney(overview.value?.avgOrderValue), color: '#e6a23c' },
  { title: '退款金额', value: fmtMoney(overview.value?.refundAmount), color: '#f56c6c' },
])

const trendOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  legend: { data: ['销售额', '订单量'], bottom: 0 },
  grid: { left: 60, right: 50, top: 30, bottom: 50 },
  xAxis: { type: 'category', data: trendRows.value.map((r) => r.dt) },
  yAxis: [
    { type: 'value', name: '金额（元）' },
    { type: 'value', name: '订单量' },
  ],
  series: [
    {
      name: '销售额',
      type: 'line',
      smooth: true,
      areaStyle: { opacity: 0.15 },
      data: trendRows.value.map((r) => r.salesAmount),
    },
    {
      name: '订单量',
      type: 'bar',
      yAxisIndex: 1,
      data: trendRows.value.map((r) => r.orderCnt),
    },
  ],
}))

const skuOption = computed(() => ({
  tooltip: { trigger: 'axis' },
  grid: { left: 150, right: 60, top: 20, bottom: 30 },
  xAxis: { type: 'value' },
  yAxis: {
    type: 'category',
    data: skuRows.value.map((r) => `${r.productName} ${r.skuSpec}`).reverse(),
    axisLabel: { width: 130, overflow: 'truncate' },
  },
  series: [{ type: 'bar', data: skuRows.value.map((r) => r.netAmount).reverse(), itemStyle: { color: '#409eff' } }],
}))

const categoryOption = computed(() => ({
  tooltip: { trigger: 'item', valueFormatter: (v: number) => fmtMoney(v) },
  legend: { bottom: 0 },
  series: [
    {
      type: 'pie',
      radius: ['40%', '65%'],
      data: categoryRows.value.map((r) => ({ name: r.categoryName, value: r.netAmount })),
    },
  ],
}))

async function load() {
  loading.value = true
  try {
    const [s, e] = range.value || []
    const [ov, trend, sku, category] = await Promise.all([
      statsApi.overview(s, e),
      statsApi.sales('day', s, e, 30),
      statsApi.sales('sku', s, e, 10),
      statsApi.sales('category', s, e, 10),
    ])
    overview.value = ov
    trendRows.value = trend.rows as DayTrendRow[]
    skuRows.value = sku.rows as SkuStatRow[]
    categoryRows.value = category.rows as CategoryStatRow[]
  } finally {
    loading.value = false
  }
}

async function refreshSummary() {
  refreshing.value = true
  try {
    const [s, e] = range.value || []
    const res = await statsApi.refreshSummary(s, e)
    ElMessage.success(`已刷新 ${res.refreshedDays} 天汇总数据`)
    load()
  } finally {
    refreshing.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading">
    <div class="page-card toolbar">
      <el-date-picker
        v-model="range"
        type="daterange"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        value-format="YYYY-MM-DD"
        style="width: 260px"
        @change="load"
      />
      <el-button :loading="refreshing" @click="refreshSummary">刷新汇总</el-button>
      <span v-if="overview" class="text-secondary">
        统计区间：{{ overview.start }} ~ {{ overview.end }}
      </span>
    </div>

    <div class="stat-cards">
      <div v-for="c in cards" :key="c.title" class="page-card stat-card">
        <div class="stat-value" :style="{ color: c.color }">{{ c.value }}</div>
        <div class="text-secondary">{{ c.title }}</div>
      </div>
    </div>

    <div class="page-card block">
      <h3 class="block-title">销售趋势（按日）</h3>
      <VChart v-if="trendRows.length" :option="trendOption" height="320px" />
      <el-empty v-else description="区间内暂无数据" />
    </div>

    <div class="two-col">
      <div class="page-card block">
        <h3 class="block-title">SKU 销售 TOP10（净额）</h3>
        <VChart v-if="skuRows.length" :option="skuOption" height="360px" />
        <el-empty v-else description="区间内暂无数据" />
      </div>
      <div class="page-card block">
        <h3 class="block-title">类目销售占比（净额）</h3>
        <VChart v-if="categoryRows.length" :option="categoryOption" height="360px" />
        <el-empty v-else description="区间内暂无数据" />
      </div>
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
.stat-cards {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  margin-bottom: 16px;
}
.stat-card {
  text-align: center;
}
.stat-value {
  font-size: 26px;
  font-weight: 700;
  font-family: 'DIN Alternate', 'Helvetica Neue', Arial, sans-serif;
}
.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
</style>
