package com.example.shop.security;

import com.example.shop.common.enums.RoleEnum;

/**
 * 当前登录用户，存入 SecurityContext。
 */
public record LoginUser(Long id, String username, String nickname, RoleEnum role) {

    public String roleAuthority() {
        return "ROLE_" + role.name();
    }
}
