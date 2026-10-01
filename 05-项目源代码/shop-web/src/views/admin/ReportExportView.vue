<script setup lang="ts">
import { reactive, ref } from 'vue'
import dayjs from 'dayjs'
import { reportApi } from '../../api'
import { ElMessage } from 'element-plus'

const end = dayjs().format('YYYY-MM-DD')
const start = dayjs().subtract(29, 'day').format('YYYY-MM-DD')

const form = reactive({
  type: 'order' as 'order' | 'sales',
  format: 'xlsx' as 'xlsx' | 'csv',
  range: [start, end] as [string, string],
})

const exporting = ref(false)

async function doExport() {
  exporting.value = true
  try {
    const [s, e] = form.range
    await reportApi.export(form.type, form.format, s, e)
    ElMessage.success('导出任务已开始下载')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="page-card export-card">
    <h3 class="block-title">报表导出</h3>
    <el-form label-width="90px" style="max-width: 560px">
      <el-form-item label="报表类型">
        <el-radio-group v-model="form.type">
          <el-radio-button value="order">订单明细报表</el-radio-button>
          <el-radio-button value="sales">销售汇总报表</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="导出格式">
        <el-radio-group v-model="form.format">
          <el-radio-button value="xlsx">Excel (.xlsx)</el-radio-button>
          <el-radio-button value="csv">CSV (.csv)</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="日期范围">
        <el-date-picker
          v-model="form.range"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 100%"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="exporting" @click="doExport">
          <el-icon style="margin-right: 6px"><Download /></el-icon>
          立即导出
        </el-button>
      </el-form-item>
    </el-form>
    <el-alert
      title="订单明细包含订单号、状态、金额、商品明细等字段；销售汇总按日统计销售额、订单量、客单价。CSV 文件使用 UTF-8 编码（带 BOM），可直接用 Excel 打开。"
      type="info"
      :closable="false"
    />
  </div>
</template>

<style scoped>
.export-card {
  max-width: 720px;
}
.block-title {
  margin: 0 0 18px;
  font-size: 15px;
}
</style>
