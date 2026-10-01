package com.example.shop.common.enums;

/**
 * 售后单状态机。
 */
public enum AfterSaleStatus {
    PENDING,    // 待审核
    APPROVED,   // 审核通过（仅退款：待执行退款即完成；退货退款：待买家寄回）
    RETURNING,  // 买家已寄回，待商家确认收货
    FINISHED,   // 退款完成，流程结束
    REJECTED,   // 已驳回
    CANCELLED;  // 买家撤销

    public static boolean canTransition(AfterSaleStatus from, AfterSaleStatus to) {
        return switch (from) {
            case PENDING -> to == APPROVED || to == REJECTED || to == CANCELLED;
            case APPROVED -> to == FINISHED || to == RETURNING;
            case RETURNING -> to == FINISHED;
            default -> false;
        };
    }
}
