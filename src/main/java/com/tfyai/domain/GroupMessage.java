package com.tfyai.domain;

/**
 * 群聊消息实体（对应表 {@code group_message}），所有雏草姬共用的群聊消息。
 * <p>{@code senderType}：USER=雏草姬（{@code senderUserId} 必填）/ TAFFY=塔菲（{@code senderUserId} 为 NULL）/
 * SUPER_XIAOFEI=超级小菲（{@code senderUserId} 为 NULL，@超级小菲 时回答）。
 * <p>{@code senderLabel} 为展示用派生字段（如「18 号雏草姬」/「taffy」/「超级小菲」），由服务层填充，不落库。
 */
public class GroupMessage {

    private Long id;
    private String senderType;
    private Long senderUserId;
    private String content;
    private Long createdAt;

    /** 展示用发送方标签（服务层填充，如「18 号雏草姬」/「taffy」），不落库。 */
    private String senderLabel;

    public GroupMessage() {
    }

    public GroupMessage(String senderType, Long senderUserId, String content, Long createdAt) {
        this.senderType = senderType;
        this.senderUserId = senderUserId;
        this.content = content;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSenderType() {
        return senderType;
    }

    public void setSenderType(String senderType) {
        this.senderType = senderType;
    }

    public Long getSenderUserId() {
        return senderUserId;
    }

    public void setSenderUserId(Long senderUserId) {
        this.senderUserId = senderUserId;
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

    public String getSenderLabel() {
        return senderLabel;
    }

    public void setSenderLabel(String senderLabel) {
        this.senderLabel = senderLabel;
    }
}
