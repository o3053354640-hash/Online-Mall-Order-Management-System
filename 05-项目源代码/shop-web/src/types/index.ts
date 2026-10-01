export interface Result<T> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export type Role = 'USER' | 'MERCHANT' | 'ADMIN'

export interface UserInfo {
  id: number
  username: string
  nickname: string
  role: Role
}

export interface Sku {
  id: number
  skuCode?: string
  specJson: string
  image?: string
  price: number
  stock: number
  lockedStock?: number
  salesCount?: number
}

export interface Product {
  id: number
  categoryId: number
  categoryName?: string
  name: string
  subtitle?: string
  mainImage?: string
  detail?: string
  status: string
  salesCount?: number
  createdAt?: string
  skus: Sku[]
}

export interface Category {
  id: number
  parentId: number
  name: string
  sort?: number
  status: string
}

export interface CartItem {
  id: number
  skuId: number
  quantity: number
  selected: number
  price: number
  subtotal: number
  specJson: string
  skuImage?: string
  availableStock: number
  productId: number
  productName: string
  productImage?: string
  onSale: boolean
}

export interface Address {
  id: number
  userId?: number
  receiver: string
  phone: string
  province: string
  city: string
  district: string
  detail: string
  isDefault: number
}

export interface OrderItem {
  id?: number
  productId: number
  productName: string
  skuSpec: string
  image?: string
  price: number
  quantity: number
}

export interface StatusLog {
  fromStatus: string | null
  toStatus: string
  remark: string
  operatorName: string
  createdAt: string
}

export interface Order {
  orderNo: string
  userId: number
  status: string
  totalAmount: number
  discountAmount: number
  freightAmount: number
  payAmount: number
  promotionDesc?: string
  refundAmount: number
  remark?: string
  cancelReason?: string
  addressSnapshot?: Record<string, string>
  itemCount: number
  items: OrderItem[]
  statusLogs?: StatusLog[]
  createdAt: string
  paidAt?: string
  shippedAt?: string
  receivedAt?: string
  completedAt?: string
  cancelledAt?: string
  preStatus?: string
}

export interface LogisticsTrace {
  time: string
  content: string
}

export interface Shipment {
  companyCode: string
  trackingNo: string
  companyName: string
  shippedAt: string
  status: string
}

export interface AfterSale {
  asNo: string
  orderNo: string
  type: string
  reason: string
  description?: string
  voucherImages?: string
  amount: number
  status: string
  preStatus?: string
  auditRemark?: string
  createdAt?: string
  auditedAt?: string
  finishedAt?: string
  orderRefundedAmount?: number
}

export interface LogisticsCompany {
  code: string
  name: string
}

export interface DayTrendRow {
  dt: string
  salesAmount: number
  orderCnt: number
  refundAmount: number
  buyerCnt: number
  avgOrderValue: number
}

export interface SkuStatRow {
  skuId: number
  productName: string
  skuSpec: string
  quantity: number
  salesAmount: number
  netAmount: number
}

export interface CategoryStatRow {
  categoryId: number
  categoryName: string
  salesAmount: number
  netAmount: number
  quantity: number
}
