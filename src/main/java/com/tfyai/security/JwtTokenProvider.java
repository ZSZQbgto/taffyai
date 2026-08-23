package com.tfyai.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 无状态 JWT 的签发与校验工具。
 * <p>令牌内只保留非敏感、非 PII 的会话信息：物理用户 id 与识别码 code，
 * 跨接口鉴权时据此从服务端重建身份（不再信任前端传来的 userId）。
 */
@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long expirationMs;

    public JwtTokenProvider(@Value("${app.jwt.secret}") String secret,
                            @Value("${app.jwt.expiration-ms}") long expirationMs) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret 至少需要 32 字节（256 位），请通过环境变量 APP_JWT_SECRET 配置");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs > 0 ? expirationMs : 604_800_000L;
    }

    /** 签发令牌。 */
    public String createToken(Long userId, String code) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .subject(code == null ? String.valueOf(userId) : code)
                .claim("uid", userId)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }

    /**
     * 校验并解析令牌。
     *
     * @return 物理用户 id；无效/过期/签名不符返回 null
     */
    public Long parseUserId(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            Object uid = claims.get("uid");
            if (uid instanceof Number num) {
                return num.longValue();
            }
            if (uid instanceof String s) {
                try {
                    return Long.valueOf(s);
                } catch (NumberFormatException ignored) {
                    // fallthrough
                }
            }
            return null;
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }
}
