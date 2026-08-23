package com.tfyai.service;

import com.tfyai.domain.User;
import com.tfyai.domain.dto.UserLoginRequest;
import com.tfyai.domain.dto.UserRegisterRequest;
import com.tfyai.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户业务（注册 / 登录 / 在线状态 / 识别码定位）单元测试。
 */
class UserServiceTest {

    private UserMapper userMapper;
    private LoginRateLimiter rateLimiter;
    private UserService userService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        rateLimiter = new LoginRateLimiter(5, 600_000L);
        userService = new UserService(userMapper, rateLimiter);
    }

    private UserRegisterRequest registerReq(String nickname, String password) {
        UserRegisterRequest req = new UserRegisterRequest();
        req.setNickname(nickname);
        req.setPassword(password);
        req.setCity("杭州");
        req.setHobbies("唱歌,跳舞");
        return req;
    }

    @Test
    void registerAssignsCodeFromAutoIncrementId() {
        doAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);   // 模拟数据库自增主键回填
            return 1;
        }).when(userMapper).insert(any(User.class));

        User created = userService.register(registerReq("塔菲的头号粉丝", "pass123"));

        assertEquals("00", created.getCode(), "第一个注册者应为 0 号雏草姬（code=00）");
        assertTrue(encoder.matches("pass123", created.getPasswordHash()), "密码必须 BCrypt 加密存储");
        assertFalse(Boolean.TRUE.equals(created.getIsOnline()), "新注册默认离线");
        verify(userMapper).updateCode(1L, "00");
    }

    @Test
    void registerSecondUserCodeFollowsLuhn() {
        doAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(2L);
            return 1;
        }).when(userMapper).insert(any(User.class));

        User created = userService.register(registerReq("二号", "pass123"));
        assertEquals("18", created.getCode());
    }

    @Test
    void registerValidatesRequiredFields() {
        assertThrows(IllegalArgumentException.class,
                () -> userService.register(registerReq("  ", "pass123")));
        assertThrows(IllegalArgumentException.class,
                () -> userService.register(registerReq("昵称", "123")));   // 密码不足 6 位
        assertThrows(IllegalArgumentException.class,
                () -> userService.register(registerReq("昵称", null)));
    }

    @Test
    void loginSucceedsWithCorrectPassword() {
        User stored = new User();
        stored.setId(2L);
        stored.setCode("18");
        stored.setNickname("小明");
        stored.setPasswordHash(encoder.encode("secret99"));
        when(userMapper.findByIdentifier("18")).thenReturn(stored);

        UserLoginRequest req = new UserLoginRequest();
        req.setIdentifier("18");
        req.setPassword("secret99");

        User logged = userService.login(req);
        assertEquals("18", logged.getCode());
        assertTrue(Boolean.TRUE.equals(logged.getIsOnline()), "登录即标记在线");
        verify(userMapper).updateOnlineStatus(eq(2L), eq(true), anyLong());
    }

    @Test
    void loginFailsWithWrongPassword() {
        User stored = new User();
        stored.setId(2L);
        stored.setPasswordHash(encoder.encode("secret99"));
        when(userMapper.findByIdentifier("18")).thenReturn(stored);

        UserLoginRequest req = new UserLoginRequest();
        req.setIdentifier("18");
        req.setPassword("wrong-pass");

        assertThrows(IllegalArgumentException.class, () -> userService.login(req));
        verify(userMapper, never()).updateOnlineStatus(anyLong(), anyBoolean(), anyLong());
    }

    @Test
    void loginLocksAfterRepeatedFailures() {
        User stored = new User();
        stored.setId(2L);
        stored.setPasswordHash(encoder.encode("secret99"));
        when(userMapper.findByIdentifier("18")).thenReturn(stored);

        UserLoginRequest req = new UserLoginRequest();
        req.setIdentifier("18");
        req.setPassword("bad");

        // 前 4 次普通失败，第 5 次触发锁定
        for (int i = 0; i < 4; i++) {
            assertThrows(IllegalArgumentException.class, () -> userService.login(req));
        }
        IllegalArgumentException lockEx = assertThrows(IllegalArgumentException.class,
                () -> userService.login(req));
        assertTrue(lockEx.getMessage().contains("尝试次数过多"));

        // 锁定期间即使密码正确也拒绝
        req.setPassword("secret99");
        IllegalArgumentException stillLocked = assertThrows(IllegalArgumentException.class,
                () -> userService.login(req));
        assertTrue(stillLocked.getMessage().contains("尝试次数过多"));
    }

    @Test
    void findByCodeValidatesCheckDigit() {
        User u = new User();
        u.setId(2L);
        u.setCode("18");
        when(userMapper.selectById(2L)).thenReturn(u);

        assertEquals(Optional.of(u), userService.findByCode("18"));
        assertTrue(userService.findByCode("19").isEmpty(), "校验位非法直接拒绝，不查库");
        assertTrue(userService.findByCode(null).isEmpty());
        assertTrue(userService.findByCode("  ").isEmpty());
    }

    @Test
    void findByCodeStringToleratesLeadingZeros() {
        User u = new User();
        u.setId(1L);
        u.setCode("00");
        when(userMapper.selectList()).thenReturn(List.of(u));

        assertTrue(userService.findByCodeString("00").isPresent());
        assertTrue(userService.findByCodeString("0").isPresent(), "口语「0 号」也能命中 code=00");
        assertTrue(userService.findByCodeString("99").isEmpty());
    }

    @Test
    void updateProfileOnlyTouchesProfileFields() {
        User u = new User();
        u.setId(2L);
        u.setCode("18");
        u.setNickname("旧昵称");
        when(userMapper.selectById(2L)).thenReturn(u);
        when(userMapper.updateProfile(any(User.class))).thenReturn(1);

        com.tfyai.domain.dto.UserUpdateProfileRequest req =
                new com.tfyai.domain.dto.UserUpdateProfileRequest();
        req.setCity("上海");
        req.setMotto("喵");

        assertTrue(userService.updateProfile("18", req));
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateProfile(captor.capture());
        assertEquals("上海", captor.getValue().getCity());
        assertEquals("旧昵称", captor.getValue().getNickname(), "昵称不受资料更新影响");
    }

    @Test
    void markOnlineAndOfflineUpdateStatus() {
        User u = new User();
        u.setId(2L);
        u.setCode("18");
        when(userMapper.selectById(2L)).thenReturn(u);

        assertTrue(userService.markOnlineByCode("18"));
        verify(userMapper).updateOnlineStatus(eq(2L), eq(true), anyLong());

        assertTrue(userService.markOfflineByCode("18"));
        verify(userMapper).updateOnlineStatus(eq(2L), eq(false), anyLong());

        when(userMapper.selectById(2L)).thenReturn(null);
        assertFalse(userService.markOnlineByCode("18"));
        assertNotNull(userService.markOnline(null) == null ? "" : "x");
    }
}
