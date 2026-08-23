package com.tfyai.memory;

import com.tfyai.domain.ChatMessage;
import com.tfyai.domain.Conversation;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import com.tfyai.service.DynamicCorpusService;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 MySQL 的对话记忆仓储（Spring AI {@link ChatMemoryRepository} 实现）。
 * <p>把 AI 上下文记忆持久化到 {@code chat_message} 表，会话重启后可恢复。
 * 每个会话以 {@link Conversation#getId()} 作为记忆的 conversationId 命名空间。
 */
@Repository
public class MysqlChatMemoryRepository implements ChatMemoryRepository {

    private final ChatMessageMapper chatMessageMapper;
    private final ConversationMapper conversationMapper;
    private final DynamicCorpusService dynamicCorpusService;

    public MysqlChatMemoryRepository(ChatMessageMapper chatMessageMapper, ConversationMapper conversationMapper,
                                     DynamicCorpusService dynamicCorpusService) {
        this.chatMessageMapper = chatMessageMapper;
        this.conversationMapper = conversationMapper;
        this.dynamicCorpusService = dynamicCorpusService;
    }

    @Override
    public List<String> findConversationIds() {
        List<String> ids = new ArrayList<>();
        for (Conversation c : conversationMapper.selectList()) {
            ids.add(String.valueOf(c.getId()));
        }
        return ids;
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        Long cid = parse(conversationId);
        if (cid == null) {
            return List.of();
        }
        List<Message> result = new ArrayList<>();
        for (ChatMessage m : chatMessageMapper.findByConversationId(cid)) {
            Message message = toDomain(m);
            if (message != null) {
                result.add(message);
            }
        }
        return result;
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        Long cid = parse(conversationId);
        if (cid == null || messages == null || messages.isEmpty()) {
            return;
        }
        // 已持久化的 USER/ASSISTANT 条数（同一会话）：Spring AI 每次会把「已有历史 + 本次新增」
        // 整体传给 saveAll，若整段重写会造成重复入库。这里只追加「超出已存条数」的尾部新增消息。
        long existingCount = chatMessageMapper.findByConversationId(cid).stream()
                .filter(m -> isPersistableType(m.getMessageType()))
                .count();
        long now = System.currentTimeMillis();
        List<ChatMessage> rows = new ArrayList<>();
        long seen = 0;
        for (Message m : messages) {
            if (isPersistable(m)) {
                if (seen >= existingCount) {
                    rows.add(new ChatMessage(cid, m.getMessageType().name(), m.getText(), now));
                }
                seen++;
            }
        }
        if (!rows.isEmpty()) {
            chatMessageMapper.insertAll(rows);
            // 动态语料：新入库的 USER/ASSISTANT 消息加入 taffy 语料池（脱敏，供自由调用但不泄露身份）
            for (ChatMessage row : rows) {
                dynamicCorpusService.addMessage(row.getConversationId(), row.getContent());
            }
        }
    }

    /** 判断 DB 行 messageType 是否需要计入已持久化数（USER/ASSISTANT）。 */
    private boolean isPersistableType(String messageType) {
        try {
            MessageType t = MessageType.valueOf(messageType);
            return t == MessageType.USER || t == MessageType.ASSISTANT;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        Long cid = parse(conversationId);
        if (cid == null) {
            return;
        }
        chatMessageMapper.deleteByConversationId(cid);
    }

    /**
     * 是否值得持久化：仅用户与助手消息进入上下文记忆表（SYSTEM/TOOL 不入库）。
     */
    private boolean isPersistable(Message m) {
        MessageType t = m.getMessageType();
        return t == MessageType.USER || t == MessageType.ASSISTANT;
    }

    private Message toDomain(ChatMessage m) {
        try {
            MessageType type = MessageType.valueOf(m.getMessageType());
            if (type == MessageType.USER) {
                return new UserMessage(m.getContent());
            }
            if (type == MessageType.ASSISTANT) {
                return new AssistantMessage(m.getContent());
            }
            return null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Long parse(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(conversationId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
