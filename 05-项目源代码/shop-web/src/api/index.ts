import http from './http'
import type {
  Address,
  AfterSale,
  CartItem,
  Category,
  DayTrendRow,
  LogisticsCompany,
  Order,
  PageResult,
  Product,
  Result,
  Role,
  Shipment,
  UserInfo,
  CategoryStatRow,
  SkuStatRow,
  LogisticsTrace,
} from '../types'

// ---------- 认证 ----------
export const authApi = {
  login: (username: string, password: string) =>
    http.post<{ token: string; user: UserInfo; menus: string[] }>('/auth/login', { username, password }),
  register: (username: string, password: string, nickname?: string) =>
    http.post<{ token: string; user: UserInfo; menus: string[] }>('/auth/register', {
      username,
      password,
      nickname,
    }),
  me: () => http.get<{ user: UserInfo; menus: string[] }>('/auth/me'),
}

// ---------- 商品 / 分类 ----------
export const productApi = {
  page: (params: { page: number; size: number; name?: string; categoryId?: number; status?: string }) =>
    http.get<PageResult<Product>>('/products', params),
  detail: (id: number) => http.get<Product>(`/products/${id}`),
  categories: () => http.get<Category[]>('/categories'),
  create: (body: ProductForm) => http.post<Product>('/products', body),
  update: (id: number, body: ProductForm) => http.put<Product>(`/products/${id}`, body),
  changeStatus: (id: number, status: string) => http.put<void>(`/products/${id}/status`, { status }),
}

export interface ProductForm {
  categoryId: number
  name: string
  subtitle?: string
  mainImage?: string
  detail?: string
  skus: SkuInput[]
}

/** 商品保存时的 SKU 输入（新增时无 id） */
export interface SkuInput {
  id?: number
  skuCode?: string
  specJson: string
  image?: string
  price: number
  stock: number
}

// ---------- 购物车 ----------
export const cartApi = {
  list: () => http.get<CartItem[]>('/cart/items'),
  add: (skuId: number, quantity = 1) => http.post<void>('/cart/items', { skuId, quantity }),
  update: (id: number, body: { quantity?: number; selected?: number }) =>
    http.put<void>(`/cart/items/${id}`, body),
  remove: (id: number) => http.delete<void>(`/cart/items/${id}`),
}

// ---------- 地址 ----------
export const addressApi = {
  list: () => http.get<Address[]>('/addresses'),
  create: (body: Omit<Address, 'id'>) => http.post<Address>('/addresses', body),
  update: (id: number, body: Omit<Address, 'id'>) => http.put<Address>(`/addresses/${id}`, body),
  remove: (id: number) => http.delete<void>(`/addresses/${id}`),
}

// ---------- 订单 ----------
export const orderApi = {
  create: (body: { addressId: number; remark?: string; requestId: string }) =>
    http.post<Order>('/orders', body),
  page: (params: { page: number; size: number; status?: string; orderNo?: string }) =>
    http.get<PageResult<Order>>('/orders', params),
  detail: (orderNo: string) => http.get<Order>(`/orders/${orderNo}`),
  cancel: (orderNo: string, reason?: string) =>
    http.put<void>(`/orders/${orderNo}/cancel`, reason ? { reason } : {}),
  accept: (orderNo: string) => http.put<void>(`/orders/${orderNo}/accept`),
  confirmReceipt: (orderNo: string) => http.put<void>(`/orders/${orderNo}/confirm-receipt`),
  ship: (orderNo: string, companyCode: string, trackingNo: string) =>
    http.put<void>(`/orders/${orderNo}/ship`, { companyCode, trackingNo }),
  logistics: (orderNo: string) =>
    http.get<{ shipment: Shipment | null; traces: LogisticsTrace[] }>(`/orders/${orderNo}/logistics`),
}

// ---------- 支付 ----------
export const payApi = {
  create: (orderNo: string, channel: string) =>
    http.post<{ payNo: string; amount: number; channel: string; expireSeconds: number }>(
      `/pay/orders/${orderNo}`,
      { channel },
    ),
  mockCashier: (payNo: string, result: 'SUCCESS' | 'FAIL') =>
    http.get<Record<string, string>>('/pay/mock-cashier', { payNo, result }),
  callback: (params: Record<string, string>) => http.post<void>('/pay/callback', params),
  query: (payNo: string) =>
    http.get<{ payNo: string; orderNo: string; amount: number; status: string; tradeNo?: string; failReason?: string }>(
      `/pay/${payNo}`,
    ),
}

// ---------- 售后 ----------
export const afterSaleApi = {
  apply: (orderNo: string, body: { type: string; reason: string; description?: string; voucherImages?: string; amount?: number }) =>
    http.post<AfterSale>(`/orders/${orderNo}/after-sales`, body),
  page: (params: { page: number; size: number; status?: string }) =>
    http.get<PageResult<AfterSale>>('/after-sales', params),
  detail: (asNo: string) => http.get<AfterSale>(`/after-sales/${asNo}`),
  audit: (asNo: string, approve: boolean, remark?: string) =>
    http.put<AfterSale>(`/after-sales/${asNo}/audit`, { approve, remark }),
  cancel: (asNo: string) => http.put<AfterSale>(`/after-sales/${asNo}/cancel`),
  returnShip: (asNo: string, trackingNo: string) =>
    http.put<AfterSale>(`/after-sales/${asNo}/return-ship`, { trackingNo }),
  returnConfirm: (asNo: string) => http.put<AfterSale>(`/after-sales/${asNo}/return-confirm`),
}

// ---------- 物流 ----------
export const logisticsApi = {
  companies: () => http.get<LogisticsCompany[]>('/logistics/companies'),
}

// ---------- 统计 / 报表 ----------
export interface Overview {
  start: string
  end: string
  netSalesAmount: number
  orderCnt: number
  avgOrderValue: number
  refundAmount: number
  buyerCnt: number
  today: DayTrendRow | null
}

export const statsApi = {
  overview: (start?: string, end?: string) => http.get<Overview>('/stats/overview', { start, end }),
  sales: (dim: 'day' | 'sku' | 'category', start?: string, end?: string, limit = 10) =>
    http.get<{ start: string; end: string; rows: DayTrendRow[] | SkuStatRow[] | CategoryStatRow[] }>(
      '/stats/sales',
      { dim, start, end, limit },
    ),
  refreshSummary: (start?: string, end?: string) =>
    http.post<{ start: string; end: string; refreshedDays: number }>('/stats/summary/refresh', { start, end }),
}

export const reportApi = {
  export: (type: 'order' | 'sales', format: 'xlsx' | 'csv', start?: string, end?: string) =>
    http.download('/reports/export', { type, format, start, end }, `${type}-report.${format}`),
}

export type { Result, Role }
