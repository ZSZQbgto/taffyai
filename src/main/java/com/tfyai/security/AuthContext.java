package com.tfyai.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/**
 * 控制器安全上下文助手：从当前请求的 SecurityContext 读取已认证身份。
 */
public final class AuthContext {

    private AuthContext() {
    }

    /** 当前已认证用户的识别码 code；未登录返回空 Optional。 */
    public static Optional<String> currentCode() {
        return currentPrincipal().map(JwtPrincipal::code);
    }

    /** 当前已认证用户的物理 id；未登录返回空 Optional。 */
    public static Optional<Long> currentUserId() {
        return currentPrincipal().map(JwtPrincipal::userId);
    }

    /** 当前是否有已认证用户。 */
    public static boolean isAuthenticated() {
        return currentPrincipal().isPresent();
    }

    private static Optional<JwtPrincipal> currentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof JwtPrincipal p) {
            return Optional.ofNullable(p);
        }
        return Optional.empty();
    }
}
