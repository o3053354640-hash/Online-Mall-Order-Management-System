import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

const http = axios.create({ baseURL: '/api', timeout: 30000 })

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('shop_token')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

http.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob') return response
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return response
      if (body.code === 401) return handleUnauthorized(body.message) as never
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return response
  },
  (error: AxiosError) => {
    const body = error.response?.data as { code?: number; message?: string } | undefined
    if (body?.code === 401) return handleUnauthorized(body.message) as never
    ElMessage.error(body?.message || error.message || '网络异常')
    return Promise.reject(error)
  },
)

function handleUnauthorized(message?: string) {
  localStorage.removeItem('shop_token')
  if (router.currentRoute.value.path !== '/login') {
    ElMessage.warning(message || '登录已过期，请重新登录')
    router.push({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
  }
  return Promise.reject(new Error(message || '未登录'))
}

export default {
  get<T = unknown>(url: string, params?: Record<string, unknown>, config?: AxiosRequestConfig) {
    return http.get(url, { params, ...config }).then((r) => (r.data as { data: T }).data)
  },
  post<T = unknown>(url: string, body?: unknown, config?: AxiosRequestConfig) {
    return http.post(url, body, config).then((r) => (r.data as { data: T }).data)
  },
  put<T = unknown>(url: string, body?: unknown, config?: AxiosRequestConfig) {
    return http.put(url, body, config).then((r) => (r.data as { data: T }).data)
  },
  delete<T = unknown>(url: string, config?: AxiosRequestConfig) {
    return http.delete(url, config).then((r) => (r.data as { data: T }).data)
  },
  /** 文件下载：返回 Blob 并触发浏览器保存 */
  async download(url: string, params?: Record<string, unknown>, fallbackName = 'export') {
    const response = await http.get(url, { params, responseType: 'blob' })
    const dispo = String(response.headers['content-disposition'] || '')
    const matched = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(dispo)
    const filename = matched ? decodeURIComponent(matched[1]) : fallbackName
    const blobUrl = URL.createObjectURL(response.data as Blob)
    const a = document.createElement('a')
    a.href = blobUrl
    a.download = filename
    a.click()
    URL.revokeObjectURL(blobUrl)
  },
}
