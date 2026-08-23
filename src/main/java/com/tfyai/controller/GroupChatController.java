package com.tfyai.controller;

import com.tfyai.domain.GroupMessage;
import com.tfyai.security.AuthContext;
import com.tfyai.service.GroupChatService;
import com.tfyai.service.GroupEventBroadcaster;
import com.tfyai.util.Messages;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * 雏草姬群聊接口（所有雏草姬共用一个群）。
 * <ul>
 *   <li>GET  /api/group/history ?limit=50               拉取最近群消息（升序）</li>
 *   <li>GET  /api/group/events  ?afterId=123            SSE 实时推送新消息（含回放缺口，取代轮询）</li>
 *   <li>GET  /api/group/poll    ?afterId=123&limit=50   增量拉取新消息（SSE 不可用时的降级兜底）</li>
 *   <li>POST /api/group/send    ?content=...            当前雏草姬发言；落库后 taffy 立即逐条即时回复</li>
 *   <li>POST /api/group/respond                         立即触发一次「即时回复积压」调度（供测试/调试）</li>
 * </ul>
 * 雏草姬发消息后由 {@code GroupChatService} 用有界队列线程池即时逐条回复（每人只回第一条，回复带 @N 号雏草姬）。
 * 群消息里 <b>@超级小菲</b> 时，由「超级小菲」独立作答，taffy 让路不回该条。
 */
@RestController
@RequestMapping("/api/group")
public class GroupChatController {

    private final GroupChatService groupChatService;
    private final GroupEventBroadcaster broadcaster;

    public GroupChatController(GroupChatService groupChatService, GroupEventBroadcaster broadcaster) {
        this.groupChatService = groupChatService;
        this.broadcaster = broadcaster;
    }

    @GetMapping("/history")
    public List<GroupMessage> history(@RequestParam(defaultValue = "50") int limit) {
        return groupChatService.history(limit);
    }

    @GetMapping("/poll")
    public List<GroupMessage> poll(@RequestParam(defaultValue = "0") Long afterId,
                                   @RequestParam(defaultValue = "100") int limit) {
        return groupChatService.after(afterId, limit);
    }

    /**
     * SSE 实时推送：新群消息（含塔菲/超级小菲回复）落库后即刻下发，取代前端定时轮询。
     * <p>建连时先以 {@code afterId} 回放缺口消息（前端按 id 去重），之后持续推送；
     * 断线由浏览器 EventSource 自动重连。事件名 {@code message}，data 为 JSON 群消息。</p>
     */
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@RequestParam(defaultValue = "0") Long afterId) {
        // 先订阅再回放：回放与实时推送的窗口重叠由前端按 id 去重，保证不丢消息
        SseEmitter emitter = broadcaster.subscribe();
        broadcaster.replay(emitter, groupChatService.after(afterId, 100));
        return emitter;
    }

    @PostMapping("/send")
    public ResponseEntity<Map<String, Object>> send(@RequestParam String content) {
        // 发言者身份一律从 JWT 取，杜绝冒名发言（V6）
        String userId = AuthContext.currentCode().orElse(null);
        try {
            GroupMessage sent = groupChatService.sendUserMessage(userId, content);
            return ResponseEntity.ok(Map.of(
                    "status", "ok",
                    "message", sent
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("status", "error", "message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("status", "error", "message", Messages.msg("发言失败：", "Failed to send: ") + e.getMessage()));
        }
    }

    /** 立即触发一次「即时回复积压」（调试/演示用）；无积压时 no-op。 */
    @PostMapping("/respond")
    public ResponseEntity<Map<String, Object>> respond() {
        groupChatService.triggerReply();
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}
