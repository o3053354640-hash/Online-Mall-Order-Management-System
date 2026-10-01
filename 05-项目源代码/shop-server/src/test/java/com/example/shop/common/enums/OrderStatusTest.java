package com.example.shop.common.enums;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单状态机白名单（技术方案 6.3）：8 态两两组合穷举校验。
 */
class OrderStatusTest {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED.put(OrderStatus.PENDING_PAYMENT, EnumSet.of(OrderStatus.PAID, OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.PAID, EnumSet.of(OrderStatus.PENDING_SHIPMENT, OrderStatus.SHIPPED, OrderStatus.AFTER_SALE));
        ALLOWED.put(OrderStatus.PENDING_SHIPMENT, EnumSet.of(OrderStatus.SHIPPED, OrderStatus.AFTER_SALE));
        ALLOWED.put(OrderStatus.SHIPPED, EnumSet.of(OrderStatus.RECEIVED, OrderStatus.AFTER_SALE));
        ALLOWED.put(OrderStatus.RECEIVED, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.AFTER_SALE));
        // 售后结束：未发货退款订单关闭为已取消，其余恢复或完成
        ALLOWED.put(OrderStatus.AFTER_SALE, EnumSet.of(
                OrderStatus.PAID, OrderStatus.PENDING_SHIPMENT, OrderStatus.SHIPPED,
                OrderStatus.RECEIVED, OrderStatus.COMPLETED, OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.COMPLETED, EnumSet.noneOf(OrderStatus.class));
        ALLOWED.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    @Test
    void transitionMatrixMatchesWhitelist() {
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                boolean expected = ALLOWED.get(from).contains(to);
                assertEquals(expected, OrderStatus.canTransition(from, to),
                        () -> from + " -> " + to + (expected ? " 应允许" : " 应拦截"));
            }
        }
    }

    @Test
    void terminalStatesRejectAllTransitions() {
        for (OrderStatus to : OrderStatus.values()) {
            assertFalse(OrderStatus.canTransition(OrderStatus.COMPLETED, to));
            assertFalse(OrderStatus.canTransition(OrderStatus.CANCELLED, to));
        }
    }

    @Test
    void afterSaleCannotGoBackToPendingPaymentOrItself() {
        assertFalse(OrderStatus.canTransition(OrderStatus.AFTER_SALE, OrderStatus.AFTER_SALE));
        assertFalse(OrderStatus.canTransition(OrderStatus.AFTER_SALE, OrderStatus.PENDING_PAYMENT));
    }

    @Test
    void applyAfterSaleOnlyForPaidToReceived() {
        Set<OrderStatus> allowed = EnumSet.of(
                OrderStatus.PAID, OrderStatus.PENDING_SHIPMENT, OrderStatus.SHIPPED, OrderStatus.RECEIVED);
        for (OrderStatus s : OrderStatus.values()) {
            assertEquals(allowed.contains(s), OrderStatus.canApplyAfterSale(s),
                    () -> s + " 的可售后标记与规则不符");
        }
        assertTrue(OrderStatus.canApplyAfterSale(OrderStatus.PAID));
        assertFalse(OrderStatus.canApplyAfterSale(OrderStatus.PENDING_PAYMENT));
        assertFalse(OrderStatus.canApplyAfterSale(OrderStatus.AFTER_SALE));
        assertFalse(OrderStatus.canApplyAfterSale(OrderStatus.COMPLETED));
        assertFalse(OrderStatus.canApplyAfterSale(OrderStatus.CANCELLED));
    }
}
