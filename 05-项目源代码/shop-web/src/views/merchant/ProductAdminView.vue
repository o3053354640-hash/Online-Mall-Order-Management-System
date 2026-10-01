<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadRequestOptions } from 'element-plus'
import { productApi, type ProductForm } from '../../api'
import http from '../../api/http'
import type { Category, Product, Sku } from '../../types'
import { fmtMoney } from '../../utils/format'

const loading = ref(false)
const rows = ref<Product[]>([])
const categories = ref<Category[]>([])
const total = ref(0)
const query = reactive({ page: 1, size: 10, name: '', status: '' })

const STATUS_LABEL: Record<string, string> = { ON_SALE: '在售', OFF_SALE: '已下架' }

async function uploadImage(
  options: { file: File; onSuccess: (...args: any[]) => void; onError: (...args: any[]) => void },
  onDone: (url: string) => void,
) {
  try {
    const fd = new FormData()
    fd.append('file', options.file)
    const data = await http.post<{ url: string }>('/files/upload', fd)
    onDone(data.url)
    ElMessage.success('图片上传成功')
    options.onSuccess(data)
  } catch (e) {
    options.onError(e as Error)
  }
}

async function uploadMainImage(options: UploadRequestOptions) {
  await uploadImage(options, (url) => (form.mainImage = url))
}

async function load() {
  loading.value = true
  try {
    const data = await productApi.page({ ...query, status: query.status || undefined })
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

// ---------- 新增 / 编辑 ----------
const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const form = reactive<ProductForm>({
  categoryId: 0,
  name: '',
  subtitle: '',
  mainImage: '',
  detail: '',
  skus: [],
})

interface SkuRow {
  id?: number
  skuCode: string
  spec1Key: string
  spec1Value: string
  spec2Key: string
  spec2Value: string
  price: number
  stock: number
  image: string
}
const skuRows = ref<SkuRow[]>([])

function openCreate() {
  editingId.value = null
  Object.assign(form, { categoryId: categories.value[0]?.id || 0, name: '', subtitle: '', mainImage: '', detail: '' })
  skuRows.value = [newSkuRow()]
  dialogVisible.value = true
}

function newSkuRow(): SkuRow {
  return { skuCode: '', spec1Key: '颜色', spec1Value: '', spec2Key: '尺寸', spec2Value: '', price: 1, stock: 0, image: '' }
}

function openEdit(row: Product) {
  editingId.value = row.id
  Object.assign(form, {
    categoryId: row.categoryId,
    name: row.name,
    subtitle: row.subtitle || '',
    mainImage: row.mainImage || '',
    detail: row.detail || '',
  })
  skuRows.value = row.skus.map((s: Sku) => {
    let spec1Key = '颜色'
    let spec1Value = ''
    let spec2Key = '尺寸'
    let spec2Value = ''
    try {
      const entries = Object.entries(JSON.parse(s.specJson) as Record<string, string>)
      if (entries[0]) [spec1Key, spec1Value] = entries[0]
      if (entries[1]) [spec2Key, spec2Value] = entries[1]
    } catch {
      /* 无规格 */
    }
    return { id: s.id, skuCode: s.skuCode || '', spec1Key, spec1Value, spec2Key, spec2Value, price: s.price, stock: s.stock, image: s.image || '' }
  })
  dialogVisible.value = true
}

async function save() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写商品名称')
    return
  }
  const skus = skuRows.value
    .filter((r) => r.spec1Value.trim() || r.spec2Value.trim())
    .map((r) => {
      const spec: Record<string, string> = {}
      if (r.spec1Key.trim() && r.spec1Value.trim()) spec[r.spec1Key.trim()] = r.spec1Value.trim()
      if (r.spec2Key.trim() && r.spec2Value.trim()) spec[r.spec2Key.trim()] = r.spec2Value.trim()
      return {
        ...(r.id ? { id: r.id } : {}),
        skuCode: r.skuCode.trim(),
        specJson: JSON.stringify(spec),
        image: r.image || undefined,
        price: r.price,
        stock: r.stock,
      }
    })
  if (skus.length === 0) {
    ElMessage.warning('至少需要一个 SKU（填写规格值）')
    return
  }
  saving.value = true
  try {
    const body: ProductForm = { ...form, name: form.name.trim(), skus }
    if (editingId.value) {
      await productApi.update(editingId.value, body)
    } else {
      await productApi.create(body)
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: Product) {
  const target = row.status === 'ON_SALE' ? 'OFF_SALE' : 'ON_SALE'
  const action = target === 'OFF_SALE' ? '下架' : '上架'
  await ElMessageBox.confirm(`确定${action}「${row.name}」吗？`, `${action}确认`, { type: 'warning' })
  await productApi.changeStatus(row.id, target)
  ElMessage.success(`已${action}`)
  load()
}

const categoryName = computed(() => (id: number) => categories.value.find((c) => c.id === id)?.name || '-')

onMounted(async () => {
  load()
  categories.value = await productApi.categories()
})
</script>

<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.name" placeholder="商品名称" clearable style="width: 200px" @keyup.enter="search" @clear="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
        <el-option label="在售" value="ON_SALE" />
        <el-option label="已下架" value="OFF_SALE" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
      <el-button type="success" @click="openCreate">新增商品</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" row-key="id">
      <el-table-column label="商品" min-width="280">
        <template #default="{ row }">
          <div class="p-cell">
            <el-image :src="row.mainImage" fit="cover" class="p-img" />
            <div>
              <div class="p-name">{{ row.name }}</div>
              <div class="text-secondary">{{ row.subtitle }}</div>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="110" align="center">
        <template #default="{ row }">{{ row.categoryName || categoryName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column label="SKU" width="70" align="center">
        <template #default="{ row }">{{ row.skus.length }}</template>
      </el-table-column>
      <el-table-column label="价格区间" width="170" align="center">
        <template #default="{ row }">
          <span class="amount">
            {{ fmtMoney(Math.min(...row.skus.map((s: Sku) => s.price))) }} ~
            {{ fmtMoney(Math.max(...row.skus.map((s: Sku) => s.price))) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="总库存" width="90" align="center">
        <template #default="{ row }">
          {{ row.skus.reduce((sum: number, s: Sku) => sum + s.stock, 0) }}
        </template>
      </el-table-column>
      <el-table-column label="销量" prop="salesCount" width="80" align="center" />
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ON_SALE' ? 'success' : 'info'" size="small">
            {{ STATUS_LABEL[row.status] || row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link :type="row.status === 'ON_SALE' ? 'danger' : 'success'" @click="toggleStatus(row)">
            {{ row.status === 'ON_SALE' ? '下架' : '上架' }}
          </el-button>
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

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑商品' : '新增商品'" width="880px" top="4vh">
      <el-form label-width="80px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="商品名称" required>
              <el-input v-model="form.name" maxlength="60" show-word-limit />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="分类" required>
              <el-select v-model="form.categoryId" style="width: 100%">
                <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="副标题">
          <el-input v-model="form.subtitle" maxlength="100" />
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="10">
            <el-form-item label="主图">
              <el-input v-model="form.mainImage" placeholder="上传或粘贴图片 URL" />
            </el-form-item>
          </el-col>
          <el-col :span="4" style="padding-top: 2px">
            <el-upload
              :http-request="uploadMainImage"
              :show-file-list="false"
              accept="image/*"
              style="display: inline-block"
            >
              <el-button size="small">上传图片</el-button>
            </el-upload>
          </el-col>
          <el-col :span="8" v-if="form.mainImage">
            <el-image :src="form.mainImage" fit="cover" style="width: 56px; height: 56px; border-radius: 4px" />
          </el-col>
        </el-row>
        <el-form-item label="商品详情">
          <el-input v-model="form.detail" type="textarea" :rows="3" maxlength="2000" show-word-limit />
        </el-form-item>

        <el-form-item label="SKU 规格">
          <div class="sku-table">
            <div class="sku-head sku-row">
              <span>规格一名称</span>
              <span>规格一值</span>
              <span>规格二名称</span>
              <span>规格二值</span>
              <span>SKU 编码</span>
              <span>价格</span>
              <span>库存</span>
              <span></span>
            </div>
            <div v-for="(r, i) in skuRows" :key="i" class="sku-row">
              <el-input v-model="r.spec1Key" size="small" placeholder="如：颜色" />
              <el-input v-model="r.spec1Value" size="small" placeholder="如：白色" />
              <el-input v-model="r.spec2Key" size="small" placeholder="如：尺寸" />
              <el-input v-model="r.spec2Value" size="small" placeholder="如：M" />
              <el-input v-model="r.skuCode" size="small" placeholder="选填" />
              <el-input-number v-model="r.price" size="small" :min="0.01" :precision="2" :controls="false" style="width: 90px" />
              <el-input-number v-model="r.stock" size="small" :min="0" :controls="false" style="width: 80px" />
              <el-button link type="danger" size="small" :disabled="skuRows.length === 1" @click="skuRows.splice(i, 1)">
                删除
              </el-button>
            </div>
            <el-button link type="primary" size="small" @click="skuRows.push(newSkuRow())">+ 添加 SKU</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.p-cell {
  display: flex;
  gap: 10px;
  align-items: center;
}
.p-img {
  width: 48px;
  height: 48px;
  border-radius: 4px;
  flex-shrink: 0;
}
.p-name {
  font-weight: 600;
  font-size: 14px;
}
.sku-table {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.sku-row {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr 1fr 1fr 100px 90px 50px;
  gap: 8px;
  align-items: center;
}
.sku-head {
  font-size: 12px;
  color: #909399;
}
</style>
