package com.example.shop.common.enums;

/**
 * 订单状态机（技术方案 6.3 节白名单）。
 */
public enum OrderStatus {
    PENDING_PAYMENT,   // 待支付
    PAID,              // 已支付（待商家接单）
    PENDING_SHIPMENT,  // 待发货（商家已接单）
    SHIPPED,           // 已发货
    RECEIVED,          // 已收货
    COMPLETED,         // 已完成
    CANCELLED,         // 已取消
    AFTER_SALE;        // 售后中

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        return switch (from) {
            case PENDING_PAYMENT -> to == PAID || to == CANCELLED;
            case PAID -> to == PENDING_SHIPMENT || to == SHIPPED || to == AFTER_SALE;
            case PENDING_SHIPMENT -> to == SHIPPED || to == AFTER_SALE;
            case SHIPPED -> to == RECEIVED || to == AFTER_SALE;
            case RECEIVED -> to == COMPLETED || to == AFTER_SALE;
            // 售后结束：未发货退款订单关闭为已取消，其余恢复或完成
            case AFTER_SALE -> to != AFTER_SALE && to != PENDING_PAYMENT;
            // COMPLETED / CANCELLED 为终态
            default -> false;
        };
    }

    /**
     * 允许发起售后申请的订单状态。
     */
    public static boolean canApplyAfterSale(OrderStatus status) {
        return status == PAID || status == PENDING_SHIPMENT
                || status == SHIPPED || status == RECEIVED;
    }
}
