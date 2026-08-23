package com.tfyai.security;

import com.tfyai.service.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 无状态（JWT）安全配置。
 * <ul>
 *   <li>公开路径：注册/登录、游客 taffy 对话、小菲弹幕、群聊历史/轮询、会话（归属由 JWT 推导）、静态资源；</li>
 *   <li>需认证路径：档案读写/在线状态、群发言、主动发言、传话、记忆清空、向量重建/召回；</li>
 *   <li>身份一律由 JWT（Authorization: Bearer）决定，前端传入的 userId 参数不再被信任。</li>
 * </ul>
 * 同时统一输出安全响应头（V8）。
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtTokenProvider tokenProvider;
    private final UserService userService;

    public SecurityConfig(JwtTokenProvider tokenProvider, UserService userService) {
        this.tokenProvider = tokenProvider;
        this.userService = userService;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())                       // 无状态 API，禁用 CSRF
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers                          // V8：安全响应头
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:"))
                        .frameOptions(fo -> fo.deny())                // X-Frame-Options: DENY
                        .referrerPolicy(rp -> rp.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .xssProtection(x -> x.disable())              // X-XSS-Protection 已被现代浏览器废弃，显式关闭避免误报
                )
                .authorizeHttpRequests(auth -> auth
                        // 公开：注册 / 登录
                        .requestMatchers(HttpMethod.POST, "/api/users/register", "/api/users/login").permitAll()
                        // 公开：游客 taffy 对话 / 小菲弹幕 / 预制提示词建议
                        .requestMatchers("/ai/chat", "/ai/chat/stream", "/ai/xiaofei/danmaku", "/ai/suggestions").permitAll()
                        // 公开：群聊历史 / 轮询 / SSE 实时推送（只读消息流，发言仍需认证）
                        .requestMatchers("/api/group/history", "/api/group/poll", "/api/group/events").permitAll()
                        // 公开：会话读写——归属由服务端从 JWT 推导（游客归 null，登录用户归本人），
                        //       前端不再传可信 userId，匿名者无法触达真实用户的会话
                        .requestMatchers("/api/conversations/**").permitAll()
                        // 静态资源
                        .requestMatchers("/", "/index.html", "/login.html", "/css/**", "/js/**", "/taffy.gif",
                                "/taffy2.gif", "/favicon.ico", "/error").permitAll()
                        // 其余一律要求认证（档案、在线状态、群发言、主动发言、传话、记忆清空、向量）
                        .anyRequest().authenticated()
                )
                // 把 JWT 解析过滤器放到用户名密码认证之前
                .addFilterAfter(new JwtAuthenticationFilter(tokenProvider, userService),
                        UsernamePasswordAuthenticationFilter.class)
                // 异常处理：未认证返回 401，禁止返回 403
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> {
                            res.setStatus(401);
                            res.setContentType("application/json;charset=UTF-8");
                            res.getWriter().write("{\"status\":\"unauthorized\",\"message\":\"请先登录\"}");
                        })
                        .accessDeniedHandler((req, res, e) -> {
                            res.setStatus(403);
                            res.setContentType("application/json;charset=UTF-8");
                            res.getWriter().write("{\"status\":\"forbidden\",\"message\":\"无权访问\"}");
                        })
                );
        return http.build();
    }
}
