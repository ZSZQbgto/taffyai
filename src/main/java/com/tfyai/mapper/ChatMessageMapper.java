package com.tfyai.mapper;

import com.tfyai.domain.ChatMessage;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 对话消息 Mapper（MyBatis），服务于前端历史展示。
 * <p>AST 上下文记忆（ChatMemoryRepository）亦复用 {@link #findByConversationId}/{@link #insertAll}。
 * <p>SQL 定义见 {@code resources/mapper/ChatMessageMapper.xml}。
 */
@Mapper
public interface ChatMessageMapper {

    /** 新增单条消息。 */
    int insert(ChatMessage message);

    /** 批量新增消息。 */
    int insertAll(List<ChatMessage> messages);

    /** 按会话查询，按创建时间升序。 */
    List<ChatMessage> findByConversationId(Long conversationId);

    /** 删除某会话下的所有消息。 */
    int deleteByConversationId(Long conversationId);
}
