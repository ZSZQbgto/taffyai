package com.tfyai.security;

import com.tfyai.domain.User;
import com.tfyai.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 解析 {@code Authorization: Bearer <jwt>}，校验令牌后把 {@link JwtPrincipal} 写入 SecurityContext。
 * <p>身份一律以此处还原的 userId/code 为准；前端传入的 userId 参数不再被信任。</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final JwtTokenProvider tokenProvider;
    private final UserService userService;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider, UserService userService) {
        this.tokenProvider = tokenProvider;
        this.userService = userService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            String token = header.substring(BEARER.length()).trim();
            Long userId = tokenProvider.parseUserId(token);
            if (userId != null) {
                // 从服务端重建身份，确保 code 是最新且属于该用户的
                userService.findById(userId).ifPresent(u -> {
                    JwtPrincipal principal = new JwtPrincipal(u.getId(), u.getCode());
                    SecurityContextHolder.getContext()
                            .setAuthentication(new JwtAuthenticationToken(principal));
                });
            }
        }
        filterChain.doFilter(request, response);
    }
}
