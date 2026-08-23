package com.tfyai.controller;

import com.tfyai.domain.ChatMessage;
import com.tfyai.domain.Conversation;
import com.tfyai.security.AuthContext;
import com.tfyai.service.ConversationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 对话会话管理 REST 接口（MySQL 持久化，按用户归属隔离 + JWT 认证）。
 * <ul>
 *   <li>GET    /api/conversations                当前登录用户（或游客）会话列表（按最近更新倒序）</li>
 *   <li>POST   /api/conversations                当前登录用户（或游客）新建会话</li>
 *   <li>GET    /api/conversations/{id}/messages  某会话的消息列表（需归属本人/游客本人）</li>
 *   <li>POST   /api/conversations/{id}/title     更新会话标题（需归属本人/游客本人）</li>
 *   <li>DELETE /api/conversations/{id}           删除会话（同归属校验）</li>
 * </ul>
 * 安全：归属一律由服务端从 JWT 推导（登录用户=本人，未登录=游客 null），不再信任前端传入的 userId 参数，
 * 因此匿名者无法读写任意真实用户的会话（V2 IDOR 修复）。
 */
@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    /** 当前登录用户（或游客）名下会话列表。 */
    @GetMapping
    public List<Conversation> list() {
        return conversationService.list(currentOwnerCode());
    }

    /** 当前登录用户（或游客）名下新建会话。mode=super 表示创建超级小菲会话。 */
    @PostMapping
    public ResponseEntity<Conversation> create(@RequestParam(required = false) String mode) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(conversationService.create(currentOwnerCode(), mode));
    }

    /** 某会话的消息列表（需归属本人/游客本人）。 */
    @GetMapping("/{id}/messages")
    public ResponseEntity<List<ChatMessage>> messages(@PathVariable Long id) {
        if (!conversationService.isOwner(id, currentOwnerCode())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(conversationService.messages(id));
    }

    /** 更新会话标题（需归属本人/游客本人）。 */
    @PostMapping("/{id}/title")
    public ResponseEntity<Map<String, Object>> updateTitle(@PathVariable Long id,
                                                           @RequestBody Map<String, String> body) {
        if (!conversationService.isOwner(id, currentOwnerCode())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        String title = body == null ? null : body.get("title");
        if (!conversationService.updateTitle(id, title)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(Map.of("status", "updated", "id", id));
    }

    /** 删除会话（需归属本人/游客本人，连同消息）。 */
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable Long id) {
        if (!conversationService.isOwner(id, currentOwnerCode())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        conversationService.delete(id);
        return ResponseEntity.ok(Map.of("status", "deleted", "id", id));
    }

    /** 从安全上下文解析当前请求者的识别码；未登录返回 null（游客）。此值来自 JWT，不被前端伪造。 */
    private String currentOwnerCode() {
        Optional<String> code = AuthContext.currentCode();
        return code.orElse(null);
    }
}
