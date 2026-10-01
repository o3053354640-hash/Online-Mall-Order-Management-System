package com.example.shop.security;

import com.example.shop.common.BizException;
import com.example.shop.common.enums.RoleEnum;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static LoginUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw new BizException(401, "未登录或登录已过期");
        }
        return user;
    }

    public static Long currentUserId() {
        return current().id();
    }

    public static RoleEnum currentRole() {
        return current().role();
    }

    public static void requireRole(RoleEnum role) {
        if (currentRole() != role) {
            throw new BizException(403, "无权限执行该操作");
        }
    }
}
