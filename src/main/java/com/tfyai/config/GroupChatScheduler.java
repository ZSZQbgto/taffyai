package com.tfyai.config;

import com.tfyai.service.GroupChatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 群聊「即时回复」的兜底泵。
 * <p>主入口是 {@link GroupChatService#sendUserMessage}：用户一发消息就立即触发 {@code triggerReply()}，
 * 由单线程执行器逐条即时回复。</p>
 * <p>本调度器每 2 秒 pump 一次 {@code triggerReply()}，作为安全阀——例如服务重启后存在未回消息、
 * 或某次异步触发丢失时，能自动补上；无积压时是安全的 no-op。taffy 不再自言自语（无主动冒泡）。</p>
 */
@Component
public class GroupChatScheduler {

    private static final Logger log = LoggerFactory.getLogger(GroupChatScheduler.class);

    private final GroupChatService groupChatService;

    public GroupChatScheduler(GroupChatService groupChatService) {
        this.groupChatService = groupChatService;
    }

    @Scheduled(fixedDelay = 2000)
    public void pump() {
        try {
            groupChatService.triggerReply();
        } catch (Exception e) {
            log.warn("[GroupChatScheduler] 群聊即时回复 pump 异常（忽略，下轮再试）", e);
        }
    }
}
