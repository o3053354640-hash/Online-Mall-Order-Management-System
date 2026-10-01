package com.example.shop.modules.auth;

import com.example.shop.common.enums.RoleEnum;

import java.util.List;
import java.util.Map;

/**
 * 按角色下发菜单（技术方案 9 节：登录后根据角色拉取菜单与路由表）。
 */
public final class MenuFactory {

    private MenuFactory() {
    }

    private static final Map<RoleEnum, List<String>> MENUS = Map.of(
            RoleEnum.USER, List.of("products", "cart", "my-orders", "addresses"),
            RoleEnum.MERCHANT, List.of("product-admin", "order-admin", "after-sale-audit"),
            RoleEnum.ADMIN, List.of("stats-dashboard", "report-export"));

    public static List<String> menusOf(RoleEnum role) {
        return MENUS.getOrDefault(role, List.of());
    }
}
