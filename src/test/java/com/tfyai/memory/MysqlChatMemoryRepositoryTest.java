package com.tfyai.memory;

import com.tfyai.domain.ChatMessage;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import com.tfyai.service.DynamicCorpusService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MySQL 对话记忆仓储（增量追加 / 类型映射）单元测试。
 */
class MysqlChatMemoryRepositoryTest {

    private ChatMessageMapper chatMessageMapper;
    private ConversationMapper conversationMapper;
    private DynamicCorpusService dynamicCorpusService;
    private MysqlChatMemoryRepository repository;

    @BeforeEach
    void setUp() {
        chatMessageMapper = mock(ChatMessageMapper.class);
        conversationMapper = mock(ConversationMapper.class);
        dynamicCorpusService = mock(DynamicCorpusService.class);
        repository = new MysqlChatMemoryRepository(chatMessageMapper, conversationMapper, dynamicCorpusService);
    }

    @Test
    void saveAllAppendsOnlyNewTailMessages() {
        // 库里已有两条（u1、a1）
        when(chatMessageMapper.findByConversationId(1L)).thenReturn(List.of(
                new ChatMessage(1L, "USER", "u1", 1L),
                new ChatMessage(1L, "ASSISTANT", "a1", 2L)
        ));

        // Spring AI 传入「已有历史 + 本次新增」整体
        List<Message> messages = List.of(
                new UserMessage("u1"),
                new AssistantMessage("a1"),
                new UserMessage("u2")
        );
        repository.saveAll("1", messages);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(chatMessageMapper).insertAll(captor.capture());
        List<ChatMessage> appended = captor.getValue();
        assertEquals(1, appended.size(), "只应增量追加新消息，不重复入库");
        assertEquals("u2", appended.get(0).getContent());
        verify(dynamicCorpusService).addMessage(1L, "u2");
    }

    @Test
    void saveAllSkipsSystemMessages() {
        when(chatMessageMapper.findByConversationId(1L)).thenReturn(List.of());

        repository.saveAll("1", List.of(new SystemMessage("sys"), new UserMessage("u1")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> captor = ArgumentCaptor.forClass(List.class);
        verify(chatMessageMapper).insertAll(captor.capture());
        assertEquals(1, captor.getValue().size(), "SYSTEM 消息不进记忆表");
        assertEquals("USER", captor.getValue().get(0).getMessageType());
    }

    @Test
    void saveAllIgnoresInvalidConversationId() {
        repository.saveAll("not-a-number", List.of(new UserMessage("x")));
        repository.saveAll(null, List.of(new UserMessage("x")));
        repository.saveAll("1", List.of());
        verify(chatMessageMapper, never()).insertAll(anyList());
    }

    @Test
    void findByConversationIdMapsUserAndAssistantOnly() {
        when(chatMessageMapper.findByConversationId(1L)).thenReturn(List.of(
                new ChatMessage(1L, "USER", "你好", 1L),
                new ChatMessage(1L, "ASSISTANT", "喵", 2L),
                new ChatMessage(1L, "SYSTEM", "不该出现", 3L)
        ));

        List<Message> messages = repository.findByConversationId("1");

        assertEquals(2, messages.size());
        assertInstanceOf(UserMessage.class, messages.get(0));
        assertInstanceOf(AssistantMessage.class, messages.get(1));
        assertEquals("你好", messages.get(0).getText());
    }

    @Test
    void findByConversationIdHandlesInvalidId() {
        assertTrue(repository.findByConversationId("abc").isEmpty());
        assertTrue(repository.findByConversationId(null).isEmpty());
    }

    @Test
    void deleteByConversationIdDelegates() {
        repository.deleteByConversationId("3");
        verify(chatMessageMapper).deleteByConversationId(3L);
        repository.deleteByConversationId("bad");
        // 非法 id 不产生新的删除调用（总数仍为 1）
        verify(chatMessageMapper, times(1)).deleteByConversationId(anyLong());
    }
}
