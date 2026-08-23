package com.tfyai.security;

/**
 * 已认证用户的身份载体（注入 SecurityContext 主身份）。
 * <p>只携带可公开的会话标识：物理用户 id 与识别码 code，绝不携带 PII/密码。</p>
 */
public record JwtPrincipal(Long userId, String code) {
}
