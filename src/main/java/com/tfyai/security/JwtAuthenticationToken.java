package com.tfyai.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;

/**
 * Spring Security 的认证令牌实现：认证后携带 {@link JwtPrincipal} 作为主身份。
 */
public class JwtAuthenticationToken extends AbstractAuthenticationToken {

    private final JwtPrincipal principal;

    public JwtAuthenticationToken(JwtPrincipal principal) {
        super(List.of());
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }
}
