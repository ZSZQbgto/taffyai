package com.tfyai.domain.dto;

/**
 * 用户个人信息更新请求体（登录后补全/修改个人资料）。
 * <p>与 {@code user} 表列一一对应；昵称、密码走注册/登录，不在本更新内改动。
 */
public class UserUpdateProfileRequest {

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

    public UserUpdateProfileRequest() {
    }

    public String getRealName() { return realName; }
    public void setRealName(String realName) { this.realName = realName; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getBirthday() { return birthday; }
    public void setBirthday(String birthday) { this.birthday = birthday; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getOccupation() { return occupation; }
    public void setOccupation(String occupation) { this.occupation = occupation; }

    public String getConstellation() { return constellation; }
    public void setConstellation(String constellation) { this.constellation = constellation; }

    public String getBloodType() { return bloodType; }
    public void setBloodType(String bloodType) { this.bloodType = bloodType; }

    public String getMotto() { return motto; }
    public void setMotto(String motto) { this.motto = motto; }

    public String getSelfIntro() { return selfIntro; }
    public void setSelfIntro(String selfIntro) { this.selfIntro = selfIntro; }

    public String getHobbies() { return hobbies; }
    public void setHobbies(String hobbies) { this.hobbies = hobbies; }
}
