package com.tfyai.domain.dto;

/**
 * 用户登录请求体：登录标识 + 密码。
 * <p>{@code identifier} 接受「昵称 或 识别码」任意一种，由后端解析。
 */
public class UserLoginRequest {

    private String identifier;
    private String password;

    public UserLoginRequest() {
    }

    public String getIdentifier() {
        return identifier;
    }

    public void setIdentifier(String identifier) {
        this.identifier = identifier;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
