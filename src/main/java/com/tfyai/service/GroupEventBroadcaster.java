package com.tfyai.service;

import com.tfyai.domain.GroupMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 群聊 SSE 实时推送（取代前端 0.8s 轮询）。
 * <p>前端通过 {@code GET /api/group/events} 订阅；任何新群消息（含塔菲/超级小菲回复）
 * 落库后立即广播给所有在线通道，前端收到即渲染。断线由浏览器 EventSource 自动重连，
 * 重连时以 {@code afterId} 回放缺口消息，轮询接口保留为降级兜底。</p>
 */
@Component
public class GroupEventBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(GroupEventBroadcaster.class);

    /** 通道超时：30 分钟；到期后浏览器 EventSource 会自动重连建立新通道。 */
    private static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    /** 创建并注册一个新的 SSE 通道。 */
    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(e -> emitters.remove(emitter));
        return emitter;
    }

    /** 广播一条新群消息到全部在线通道（坏通道自动清理）。 */
    public void publish(GroupMessage message) {
        if (message == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(message.getId()))
                        .name("message")
                        .data(message, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
            }
        }
    }

    /** 回放缺口消息（订阅时调用，补齐建连前已落库的消息；前端按 id 去重）。 */
    public void replay(SseEmitter emitter, List<GroupMessage> backlog) {
        for (GroupMessage m : backlog) {
            try {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(m.getId()))
                        .name("message")
                        .data(m, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
                return;
            }
        }
    }

    /** 当前在线通道数（监控/调试用）。 */
    public int subscriberCount() {
        return emitters.size();
    }

    /** 每 25 秒心跳，防止反向代理/浏览器把空闲长连接判死。 */
    @Scheduled(fixedDelay = 25_000L)
    public void heartbeat() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("hb"));
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
            }
        }
        log.debug("[GroupEventBroadcaster] 心跳，当前在线通道 {} 个", emitters.size());
    }
}
