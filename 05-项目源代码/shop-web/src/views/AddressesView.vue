<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { addressApi } from '../api'
import type { Address } from '../types'

const loading = ref(false)
const rows = ref<Address[]>([])
const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const emptyForm = {
  receiver: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  detail: '',
  isDefault: 0,
}
const form = reactive({ ...emptyForm })

const rules: FormRules = {
  receiver: [{ required: true, message: '请输入收货人', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '手机号格式不正确', trigger: 'blur' },
  ],
  province: [{ required: true, message: '请输入省份', trigger: 'blur' }],
  city: [{ required: true, message: '请输入城市', trigger: 'blur' }],
  district: [{ required: true, message: '请输入区县', trigger: 'blur' }],
  detail: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
}

async function load() {
  loading.value = true
  try {
    rows.value = await addressApi.list()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, emptyForm)
  dialogVisible.value = true
}

function openEdit(row: Address) {
  editingId.value = row.id
  Object.assign(form, {
    receiver: row.receiver,
    phone: row.phone,
    province: row.province,
    city: row.city,
    district: row.district,
    detail: row.detail,
    isDefault: row.isDefault,
  })
  dialogVisible.value = true
}

async function save() {
  await formRef.value?.validate()
  saving.value = true
  try {
    const body = { ...form }
    if (editingId.value) {
      await addressApi.update(editingId.value, body)
    } else {
      await addressApi.create(body)
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function onRemove(row: Address) {
  await ElMessageBox.confirm(`确定删除 ${row.receiver} 的地址吗？`, '删除确认', { type: 'warning' })
  await addressApi.remove(row.id)
  ElMessage.success('已删除')
  load()
}

async function setDefault(row: Address) {
  await addressApi.update(row.id, { ...row, isDefault: 1 })
  ElMessage.success('已设为默认地址')
  load()
}

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新增地址</el-button>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" row-key="id">
      <el-table-column label="收货人" prop="receiver" width="120" />
      <el-table-column label="手机号" prop="phone" width="140" />
      <el-table-column label="地址" min-width="300">
        <template #default="{ row }">
          {{ row.province }}{{ row.city }}{{ row.district }}{{ row.detail }}
          <el-tag v-if="row.isDefault === 1" size="small" type="primary" style="margin-left: 6px">默认</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.isDefault !== 1" link type="primary" @click="setDefault(row)">设为默认</el-button>
          <el-button link type="danger" @click="onRemove(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="还没有收货地址" />
      </template>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑地址' : '新增地址'" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="收货人" prop="receiver">
          <el-input v-model="form.receiver" maxlength="20" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" maxlength="11" />
        </el-form-item>
        <el-form-item label="省" prop="province">
          <el-input v-model="form.province" maxlength="20" />
        </el-form-item>
        <el-form-item label="市" prop="city">
          <el-input v-model="form.city" maxlength="20" />
        </el-form-item>
        <el-form-item label="区/县" prop="district">
          <el-input v-model="form.district" maxlength="20" />
        </el-form-item>
        <el-form-item label="详细地址" prop="detail">
          <el-input v-model="form.detail" type="textarea" :rows="2" maxlength="120" show-word-limit />
        </el-form-item>
        <el-form-item label="默认地址">
          <el-switch :model-value="form.isDefault === 1" @change="(v: boolean) => (form.isDefault = v ? 1 : 0)" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
