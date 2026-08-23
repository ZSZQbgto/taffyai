package com.tfyai.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * 注册用户（雏草姬档案）实体，对应表 {@code user}。
 * <p>{@code code} = 语义识别码（登记序号从 0 起 + Luhn 校验位，如 0 号雏草姬的 code="00"）；
 * {@code passwordHash} 以 BCrypt 存储，绝不明文，且不出现在任何对外 JSON 响应。
 */
public class User {

    private Long id;
    /** 语义识别码（纯数字字符串，登记序号 0 起 + 校验位，如 "00"/"18"）。 */
    private String code;
    /** BCrypt 哈希（Jackson 序列化时忽略，绝不外泄）。 */
    private String passwordHash;
    private String nickname;
    private String realName;
    private String gender;
    private String birthday;
    private String phone;
    private String email;
    private String city;
    private String occupation;
    private String constellation;
    private String bloodType;
    private String motto;
    private String selfIntro;
    private String hobbies;
    private Long createdAt;
    /** 在线状态：1=在线，0=离线。 */
    private Boolean isOnline;
    /** 最后活跃时间（毫秒时间戳）。 */
    private Long lastActiveAt;

    public User() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    @JsonIgnore
    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public String getBirthday() {
        return birthday;
    }

    public void setBirthday(String birthday) {
        this.birthday = birthday;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getOccupation() {
        return occupation;
    }

    public void setOccupation(String occupation) {
        this.occupation = occupation;
    }

    public String getConstellation() {
        return constellation;
    }

    public void setConstellation(String constellation) {
        this.constellation = constellation;
    }

    public String getBloodType() {
        return bloodType;
    }

    public void setBloodType(String bloodType) {
        this.bloodType = bloodType;
    }

    public String getMotto() {
        return motto;
    }

    public void setMotto(String motto) {
        this.motto = motto;
    }

    public String getSelfIntro() {
        return selfIntro;
    }

    public void setSelfIntro(String selfIntro) {
        this.selfIntro = selfIntro;
    }

    public String getHobbies() {
        return hobbies;
    }

    public void setHobbies(String hobbies) {
        this.hobbies = hobbies;
    }

    public Long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Long createdAt) {
        this.createdAt = createdAt;
    }

    public Boolean getIsOnline() {
        return isOnline;
    }

    public void setIsOnline(Boolean online) {
        isOnline = online;
    }

    public Long getLastActiveAt() {
        return lastActiveAt;
    }

    public void setLastActiveAt(Long lastActiveAt) {
        this.lastActiveAt = lastActiveAt;
    }

    @Override
    public String toString() {
        return "User{id=" + id + ", code=" + code + ", nickname='" + nickname + "'}";
    }
}
