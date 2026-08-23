package com.tfyai.controller;

import com.tfyai.domain.User;
import com.tfyai.domain.dto.UserLoginRequest;
import com.tfyai.domain.dto.UserRegisterRequest;
import com.tfyai.domain.dto.UserUpdateProfileRequest;
import com.tfyai.security.AuthContext;
import com.tfyai.security.JwtTokenProvider;
import com.tfyai.service.UserService;
import com.tfyai.util.Messages;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 注册用户（雏草姬档案）REST 接口。
 * <ul>
 *   <li>POST /api/users/register        注册（识别码自增+校验位、密码 BCrypt）→ 下发 JWT token</li>
 *   <li>POST /api/users/login           登录（识别码 + 密码）→ 下发 JWT token</li>
 *   <li>GET  /api/users/{code}          查档案（需认证且仅本人）</li>
 *   <li>PUT  /api/users/{code}          改档案（需认证且仅本人）</li>
 *   <li>POST /api/users/{code}/online  /offline  在线/离线（需认证且仅本人）</li>
 * </ul>
 * 安全：档案/在线接口一律要求 JWT 认证且校验归属（code 必须等于当前登录用户），匿名无法枚举或越权读取 PII。
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final JwtTokenProvider tokenProvider;

    public UserController(UserService userService, JwtTokenProvider tokenProvider) {
        this.userService = userService;
        this.tokenProvider = tokenProvider;
    }

    /** 注册。返回识别码 + 不含密码哈希的档案 + 登录 token。 */
    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody UserRegisterRequest req) {
        try {
            User u = userService.register(req);
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("status", "registered");
            resp.put("code", u.getCode());
            resp.put("user", u);
            resp.put("token", tokenProvider.createToken(u.getId(), u.getCode()));
            return ResponseEntity.status(HttpStatus.CREATED).body(resp);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("status", "error", "message", e.getMessage()));
        }
    }

    /** 登录。返回识别码 + 档案 + JWT token。 */
    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody UserLoginRequest req) {
        try {
            User u = userService.login(req);
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("status", "ok");
            resp.put("user", u);
            resp.put("token", tokenProvider.createToken(u.getId(), u.getCode()));
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "error", "message", e.getMessage()));
        }
    }

    /**
     * 按识别码查档案。需认证且仅限本人（code 必须等于当前登录用户识别码），阻断越权读取与匿名枚举。
     */
    @GetMapping("/{code}")
    public ResponseEntity<?> get(@PathVariable String code) {
        Optional<String> current = AuthContext.currentCode();
        if (current.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "error", "message", Messages.msg("请先登录", "Please log in first")));
        }
        if (!current.get().equals(code)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("status", "error", "message", Messages.msg("无权查看他人档案", "No permission to view others' profiles")));
        }
        return userService.findByCode(code)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** 更新个人信息。需认证且仅限本人。 */
    @PutMapping("/{code}")
    public ResponseEntity<?> updateProfile(@PathVariable String code,
                                           @RequestBody UserUpdateProfileRequest req) {
        Optional<String> current = AuthContext.currentCode();
        if (current.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "error", "message", Messages.msg("请先登录", "Please log in first")));
        }
        if (!current.get().equals(code)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("status", "error", "message", Messages.msg("无权修改他人档案", "No permission to edit others' profiles")));
        }
        if (!userService.updateProfile(code, req)) {
            return ResponseEntity.notFound().build();
        }
        return userService.findByCode(code)
                .map(u -> ResponseEntity.ok(Map.of("status", "updated", "user", u)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** 标记在线（登录 / 心跳）：POST /api/users/{code}/online */
    @PostMapping("/{code}/online")
    public ResponseEntity<?> markOnline(@PathVariable String code) {
        Optional<String> current = AuthContext.currentCode();
        if (current.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "error", "message", Messages.msg("请先登录", "Please log in first")));
        }
        if (!current.get().equals(code)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("status", "error", "message", Messages.msg("无权操作他人账号", "No permission to operate others' accounts")));
        }
        if (!userService.markOnlineByCode(code)) {
            return ResponseEntity.notFound().build();
        }
        return userService.findByCode(code)
                .map(u -> ResponseEntity.ok(Map.of("status", "online", "user", u)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** 标记离线（退出登录）：POST /api/users/{code}/offline */
    @PostMapping("/{code}/offline")
    public ResponseEntity<?> markOffline(@PathVariable String code) {
        Optional<String> current = AuthContext.currentCode();
        if (current.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("status", "error", "message", Messages.msg("请先登录", "Please log in first")));
        }
        if (!current.get().equals(code)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("status", "error", "message", Messages.msg("无权操作他人账号", "No permission to operate others' accounts")));
        }
        if (!userService.markOfflineByCode(code)) {
            return ResponseEntity.notFound().build();
        }
        return userService.findByCode(code)
                .map(u -> ResponseEntity.ok(Map.of("status", "offline", "user", u)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
