export const ORDER_STATUS: Record<string, { label: string; type: 'primary' | 'success' | 'warning' | 'danger' | 'info' }> = {
  PENDING_PAYMENT: { label: '待支付', type: 'warning' },
  PAID: { label: '已支付', type: 'primary' },
  PENDING_SHIPMENT: { label: '待发货', type: 'primary' },
  SHIPPED: { label: '已发货', type: 'success' },
  RECEIVED: { label: '已收货', type: 'success' },
  COMPLETED: { label: '已完成', type: 'info' },
  CANCELLED: { label: '已取消', type: 'info' },
  AFTER_SALE: { label: '售后中', type: 'danger' },
}

export const AFTER_SALE_STATUS: Record<string, { label: string; type: 'primary' | 'success' | 'warning' | 'danger' | 'info' }> = {
  PENDING: { label: '待审核', type: 'warning' },
  APPROVED: { label: '审核通过', type: 'primary' },
  RETURNING: { label: '退货中', type: 'primary' },
  FINISHED: { label: '已完成', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  CANCELLED: { label: '已撤销', type: 'info' },
}

export const AFTER_SALE_TYPE: Record<string, string> = {
  REFUND: '仅退款',
  RETURN_REFUND: '退货退款',
}

export function fmtMoney(v?: number | null): string {
  if (v === undefined || v === null) return '-'
  return '¥' + Number(v).toFixed(2)
}

export function fmtTime(v?: string | null): string {
  if (!v) return '-'
  return v.replace('T', ' ').slice(0, 19)
}

/** 后端规格为 JSON 字符串，如 {"颜色":"白","尺码":"M"}；异常时原样返回 */
export function fmtSpec(spec?: string | null): string {
  if (!spec) return ''
  try {
    const obj = JSON.parse(spec)
    return Object.values(obj).join(' / ')
  } catch {
    return spec
  }
}

/** 订单主状态展示步骤条用 */
export const ORDER_STEPS = [
  'PENDING_PAYMENT',
  'PAID',
  'SHIPPED',
  'RECEIVED',
  'COMPLETED',
] as const
