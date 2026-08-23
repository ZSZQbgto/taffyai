package com.tfyai.domain;

/**
 * 对话会话实体（对应表 {@code conversation}）。
 * <p>{@code id} 与 {@code created_at} 由数据库 / 服务层管理，新建时无需设置 {@code id}。
 */
public class Conversation {

    private Long id;
    private String title;
    private String mode;
    private Long userId;
    private Long createdAt;
    private Long updatedAt;

    public Conversation() {
    }

    public Conversation(Long id, String title, String mode, Long userId, Long createdAt, Long updatedAt) {
        this.id = id;
        this.title = title;
        this.mode = mode;
        this.userId = userId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Long createdAt) {
        this.createdAt = createdAt;
    }

    public Long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Long updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public String toString() {
        return "Conversation{id=" + id + ", title='" + title + "', updatedAt=" + updatedAt + '}';
    }
}
