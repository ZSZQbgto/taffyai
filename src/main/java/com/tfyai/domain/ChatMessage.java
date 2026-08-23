package com.tfyai.domain;

/**
 * 对话消息实体（对应表 {@code chat_message}），用于前端历史展示。
 * <p>{@code messageType} 取值：USER / ASSISTANT / SYSTEM / TOOL。
 */
public class ChatMessage {

    private Long id;
    private Long conversationId;
    private String messageType;
    private String content;
    private Long createdAt;

    public ChatMessage() {
    }

    public ChatMessage(Long conversationId, String messageType, String content, Long createdAt) {
        this.conversationId = conversationId;
        this.messageType = messageType;
        this.content = content;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public String getMessageType() {
        return messageType;
    }

    public void setMessageType(String messageType) {
        this.messageType = messageType;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Long createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "ChatMessage{id=" + id + ", conversationId=" + conversationId
                + ", type=" + messageType + ", createdAt=" + createdAt + '}';
    }
}
