package com.example.shop.common.enums;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 售后单状态机白名单穷举校验。
 */
class AfterSaleStatusTest {

    private static final Map<AfterSaleStatus, Set<AfterSaleStatus>> ALLOWED = new EnumMap<>(AfterSaleStatus.class);

    static {
        ALLOWED.put(AfterSaleStatus.PENDING, EnumSet.of(
                AfterSaleStatus.APPROVED, AfterSaleStatus.REJECTED, AfterSaleStatus.CANCELLED));
        ALLOWED.put(AfterSaleStatus.APPROVED, EnumSet.of(
                AfterSaleStatus.FINISHED, AfterSaleStatus.RETURNING));
        ALLOWED.put(AfterSaleStatus.RETURNING, EnumSet.of(AfterSaleStatus.FINISHED));
        ALLOWED.put(AfterSaleStatus.FINISHED, EnumSet.noneOf(AfterSaleStatus.class));
        ALLOWED.put(AfterSaleStatus.REJECTED, EnumSet.noneOf(AfterSaleStatus.class));
        ALLOWED.put(AfterSaleStatus.CANCELLED, EnumSet.noneOf(AfterSaleStatus.class));
    }

    @Test
    void transitionMatrixMatchesWhitelist() {
        for (AfterSaleStatus from : AfterSaleStatus.values()) {
            for (AfterSaleStatus to : AfterSaleStatus.values()) {
                assertEquals(ALLOWED.get(from).contains(to), AfterSaleStatus.canTransition(from, to),
                        () -> from + " -> " + to);
            }
        }
    }
}
