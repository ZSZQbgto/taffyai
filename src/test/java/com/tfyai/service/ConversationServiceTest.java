package com.tfyai.service;

import com.tfyai.domain.Conversation;
import com.tfyai.domain.User;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 会话业务（归属隔离 / 删除联动 / 跨用户传话）单元测试。
 */
class ConversationServiceTest {

    private ConversationMapper conversationMapper;
    private ChatMessageMapper chatMessageMapper;
    private UserService userService;
    private DynamicCorpusService dynamicCorpusService;
    private CorpusVectorService corpusVectorService;
    private ConversationService service;

    @BeforeEach
    void setUp() {
        conversationMapper = mock(ConversationMapper.class);
        chatMessageMapper = mock(ChatMessageMapper.class);
        userService = mock(UserService.class);
        dynamicCorpusService = mock(DynamicCorpusService.class);
        corpusVectorService = mock(CorpusVectorService.class);
        service = new ConversationService(conversationMapper, chatMessageMapper,
                userService, dynamicCorpusService, corpusVectorService);
    }

    private User user(long id, String code) {
        User u = new User();
        u.setId(id);
        u.setCode(code);
        return u;
    }

    @Test
    void createForLoggedInUserOwnsConversation() {
        when(userService.findByCode("18")).thenReturn(Optional.of(user(2L, "18")));

        Conversation c = service.create("18");

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationMapper).insert(captor.capture());
        assertEquals(2L, captor.getValue().getUserId());
        assertEquals("taffy", captor.getValue().getMode());
        assertEquals("新对话", captor.getValue().getTitle());
    }

    @Test
    void createGuestConversationHasNullOwner() {
        Conversation c = service.create(null);
        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationMapper).insert(captor.capture());
        assertNull(captor.getValue().getUserId(), "游客会话 user_id 应为 null");
    }

    @Test
    void createSuperModeUsesSuperPersona() {
        Conversation c = service.create(null, "super");
        assertEquals("super", c.getMode());
        assertEquals("超级小菲", c.getTitle());
    }

    @Test
    void isOwnerEnforcesUserIsolation() {
        Conversation conv = new Conversation(1L, "t", "taffy", 2L, 0L, 0L);
        when(conversationMapper.selectById(1L)).thenReturn(conv);
        when(userService.findByCode("18")).thenReturn(Optional.of(user(2L, "18")));
        when(userService.findByCode("26")).thenReturn(Optional.of(user(3L, "26")));

        assertTrue(service.isOwner(1L, "18"));
        assertFalse(service.isOwner(1L, "26"), "其他用户不可触达他人会话");
        assertFalse(service.isOwner(1L, null), "游客不可触达登录用户会话");
        assertFalse(service.isOwner(99L, "18"), "会话不存在视为非归属");
    }

    @Test
    void deleteCascadesMessagesAndCorpusReindex() {
        when(dynamicCorpusService.removeConversation(1L)).thenReturn(true);

        service.delete(1L);

        verify(chatMessageMapper).deleteByConversationId(1L);
        verify(conversationMapper).delete(1L);
        verify(corpusVectorService).reindexInPlace();
    }

    @Test
    void deleteSkipsReindexWhenNoCorpusRemoved() {
        when(dynamicCorpusService.removeConversation(1L)).thenReturn(false);

        service.delete(1L);

        verify(corpusVectorService, never()).reindexInPlace();
    }

    @Test
    void updateTitleTruncatesOverlongInput() {
        when(conversationMapper.selectById(1L)).thenReturn(new Conversation(1L, "旧", "taffy", null, 0L, 0L));
        when(conversationMapper.updateTitle(anyLong(), anyString(), anyLong())).thenReturn(1);

        String longTitle = "题".repeat(200);
        assertTrue(service.updateTitle(1L, longTitle));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(conversationMapper).updateTitle(eq(1L), captor.capture(), anyLong());
        assertEquals(128, captor.getValue().length(), "标题应截断到 128 字符");
    }

    @Test
    void updateTitleRejectsBlank() {
        assertFalse(service.updateTitle(1L, "   "));
        verify(conversationMapper, never()).updateTitle(anyLong(), anyString(), anyLong());
    }

    @Test
    void crossUserDigestReturnsNullForUnknownTarget() {
        when(userService.findByCode("99")).thenReturn(Optional.empty());
        assertNull(service.crossUserDigest("99", 2, 8));
    }

    @Test
    void crossUserDigestBuildsSummaryFromTargetConversations() {
        when(userService.findByCode("26")).thenReturn(Optional.of(user(3L, "26")));
        Conversation conv = new Conversation(7L, "闲聊", "taffy", 3L, 0L, 0L);
        when(conversationMapper.selectListByUser(3L)).thenReturn(List.of(conv));
        when(chatMessageMapper.findByConversationId(7L)).thenReturn(List.of(
                new com.tfyai.domain.ChatMessage(7L, "USER", "26 号在聊猫", 1L),
                new com.tfyai.domain.ChatMessage(7L, "ASSISTANT", "塔菲接了话", 2L),
                new com.tfyai.domain.ChatMessage(7L, "SYSTEM", "系统消息应被过滤", 3L)
        ));

        String digest = service.crossUserDigest("26", 2, 8);

        assertTrue(digest.contains("26 号雏草姬"));
        assertTrue(digest.contains("26 号在聊猫"));
        assertTrue(digest.contains("塔菲接了话"));
        assertFalse(digest.contains("系统消息应被过滤"));
    }

    @Test
    void deliverRelayCreatesConversationWhenTargetHasNone() {
        when(userService.findByCode("26")).thenReturn(Optional.of(user(3L, "26")));
        when(conversationMapper.selectListByUser(3L)).thenReturn(List.of());
        doAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            c.setId(9L);
            return 1;
        }).when(conversationMapper).insert(any(Conversation.class));

        Long convId = service.deliverRelay("26", "塔菲的转述内容");

        assertEquals(9L, convId);
        verify(chatMessageMapper).insert(any(com.tfyai.domain.ChatMessage.class));
        verify(conversationMapper).touch(eq(9L), anyLong());
    }

    @Test
    void deliverRelayReturnsNullForUnknownTarget() {
        when(userService.findByCode("99")).thenReturn(Optional.empty());
        assertNull(service.deliverRelay("99", "任何内容"));
        verify(chatMessageMapper, never()).insert(any());
    }
}
