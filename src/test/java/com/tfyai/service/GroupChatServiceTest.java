package com.tfyai.service;

import com.tfyai.domain.GroupMessage;
import com.tfyai.domain.User;
import com.tfyai.mapper.GroupMessageMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 群聊业务（发言校验 / 限流 / 即时回复 / @超级小菲 / SSE 广播）单元测试。
 * <p>回复由线程池异步执行，验证使用 {@code verify(timeout(...))} 等待。</p>
 */
class GroupChatServiceTest {

    private GroupMessageMapper mapper;
    private UserService userService;
    private ChatClient client;
    private TaffyPromptService promptService;
    private SuperXiaofeiPromptService superPromptService;
    private GroupEventBroadcaster broadcaster;
    private GroupChatService service;

    @BeforeEach
    void setUp() {
        mapper = mock(GroupMessageMapper.class);
        userService = mock(UserService.class);
        client = mock(ChatClient.class, Mockito.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(client);
        promptService = mock(TaffyPromptService.class);
        superPromptService = mock(SuperXiaofeiPromptService.class);
        broadcaster = mock(GroupEventBroadcaster.class);
        service = new GroupChatService(mapper, userService, builder,
                promptService, superPromptService, broadcaster, 2, 16);
        // 默认群里无待回消息：发言后的异步回复任务为 no-op，不干扰同步断言
        when(mapper.selectRecent(anyInt())).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    private User user(long id, String code) {
        User u = new User();
        u.setId(id);
        u.setCode(code);
        return u;
    }

    @Test
    void sendRejectsGuest() {
        when(userService.findByCode("18")).thenReturn(Optional.empty());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.sendUserMessage("18", "大家好"));
        assertTrue(ex.getMessage().contains("只有登录"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void sendRejectsBlankContent() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.sendUserMessage("18", "   "));
        assertTrue(ex.getMessage().contains("消息不能为空"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void sendRateLimitsWithinFiveSeconds() {
        when(userService.findByCode("18")).thenReturn(Optional.of(user(2L, "18")));
        when(mapper.latestUserMessageAt(2L)).thenReturn(System.currentTimeMillis());   // 刚发过

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.sendUserMessage("18", "又来一条"));
        assertTrue(ex.getMessage().contains("发言太快啦"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void sendPersistsPublishesAndDecoratesLabel() {
        when(userService.findByCode("18")).thenReturn(Optional.of(user(2L, "18")));
        when(userService.findById(2L)).thenReturn(Optional.of(user(2L, "18")));
        when(mapper.latestUserMessageAt(2L)).thenReturn(null);

        GroupMessage sent = service.sendUserMessage("18", "大家好呀");

        ArgumentCaptor<GroupMessage> captor = ArgumentCaptor.forClass(GroupMessage.class);
        verify(mapper).insert(captor.capture());
        assertEquals("USER", captor.getValue().getSenderType());
        assertEquals(2L, captor.getValue().getSenderUserId());
        assertEquals("大家好呀", captor.getValue().getContent());
        verify(broadcaster).publish(any(GroupMessage.class));   // 落库后立即 SSE 推送
        assertEquals("18 号雏草姬", sent.getSenderLabel());
    }

    @Test
    void asyncReplyGeneratedWithMentionForPendingUserMessage() {
        GroupMessage userMsg = new GroupMessage("USER", 2L, "塔菲在吗", System.currentTimeMillis());
        userMsg.setId(5L);
        when(mapper.selectRecent(anyInt())).thenReturn(List.of(userMsg));
        when(userService.findById(2L)).thenReturn(Optional.of(user(2L, "18")));
        when(promptService.buildSystem(any(), any(), any())).thenReturn("system-prompt");
        when(client.prompt().system(anyString()).user(anyString()).call().content())
                .thenReturn("喵~");

        service.triggerReply();

        ArgumentCaptor<GroupMessage> captor = ArgumentCaptor.forClass(GroupMessage.class);
        verify(mapper, timeout(5000)).insert(captor.capture());
        GroupMessage reply = captor.getValue();
        assertEquals("TAFFY", reply.getSenderType());
        assertNull(reply.getSenderUserId());
        assertTrue(reply.getContent().startsWith("@18 号雏草姬"),
                "模型未带点名时应自动补上「@N 号雏草姬」，实际：" + reply.getContent());
        verify(broadcaster, timeout(5000)).publish(any(GroupMessage.class));
    }

    @Test
    void superMentionRoutesToSuperXiaofeiInsteadOfTaffy() {
        GroupMessage userMsg = new GroupMessage("USER", 2L, "@超级小菲 1+1 等于几", System.currentTimeMillis());
        userMsg.setId(6L);
        when(mapper.selectRecent(anyInt())).thenReturn(List.of(userMsg));
        when(userService.findById(2L)).thenReturn(Optional.of(user(2L, "18")));
        when(superPromptService.buildSystem(any())).thenReturn("super-system");
        when(client.prompt().system(anyString()).user(anyString()).call().content())
                .thenReturn("等于 2");

        service.triggerReply();

        ArgumentCaptor<GroupMessage> captor = ArgumentCaptor.forClass(GroupMessage.class);
        verify(mapper, timeout(5000)).insert(captor.capture());
        assertEquals("SUPER_XIAOFEI", captor.getValue().getSenderType(), "@超级小菲 应由小菲回答");
        assertTrue(captor.getValue().getContent().startsWith("@18 号雏草姬"));
    }

    @Test
    void repliedMessageIsCoveredAndNotRepliedTwice() {
        GroupMessage userMsg = new GroupMessage("USER", 2L, "第一条", System.currentTimeMillis());
        userMsg.setId(5L);
        when(mapper.selectRecent(anyInt())).thenReturn(List.of(userMsg));
        when(userService.findById(2L)).thenReturn(Optional.of(user(2L, "18")));
        when(promptService.buildSystem(any(), any(), any())).thenReturn("system-prompt");
        when(client.prompt().system(anyString()).user(anyString()).call().content()).thenReturn("喵");

        service.triggerReply();
        verify(mapper, timeout(5000)).insert(any(GroupMessage.class));

        // 再次触发：同一条消息已被覆盖游标跳过，等待一段时间确认总回复数仍为 1（不重复回）
        service.triggerReply();
        verify(mapper, after(500).times(1)).insert(any(GroupMessage.class));
    }
}
