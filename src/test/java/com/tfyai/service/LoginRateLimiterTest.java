package com.tfyai.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录失败限流 / 锁定（防暴力破解）单元测试。
 */
class LoginRateLimiterTest {

    @Test
    void locksAfterMaxFailures() {
        LoginRateLimiter limiter = new LoginRateLimiter(3, 60_000L);
        String id = "18";

        assertFalse(limiter.isLocked(id));
        assertEquals(0L, limiter.onFailure(id));      // 第 1 次失败：未达阈值
        assertFalse(limiter.isLocked(id));
        assertEquals(0L, limiter.onFailure(id));      // 第 2 次失败：未达阈值
        assertFalse(limiter.isLocked(id));

        long lockedFor = limiter.onFailure(id);       // 第 3 次：达到阈值 → 锁定
        assertEquals(60_000L, lockedFor);
        assertTrue(limiter.isLocked(id));
    }

    @Test
    void successResetsFailureCounter() {
        LoginRateLimiter limiter = new LoginRateLimiter(2, 60_000L);
        limiter.onFailure("taffy");
        limiter.onSuccess("taffy");
        // 重置后又能容忍满额失败次数
        assertEquals(0L, limiter.onFailure("taffy"));
        assertFalse(limiter.isLocked("taffy"));
    }

    @Test
    void lockExpiresAfterLockMs() throws InterruptedException {
        LoginRateLimiter limiter = new LoginRateLimiter(1, 50L);
        assertTrue(limiter.onFailure("x") > 0);
        assertTrue(limiter.isLocked("x"));
        Thread.sleep(90);
        assertFalse(limiter.isLocked("x"), "锁定期过后应自动解锁");
    }

    @Test
    void identifiersAreCaseAndSpaceInsensitive() {
        LoginRateLimiter limiter = new LoginRateLimiter(1, 60_000L);
        limiter.onFailure("  Taffy  ");
        assertTrue(limiter.isLocked("taffy"));
        assertTrue(limiter.isLocked("TAFFY"));
    }

    @Test
    void nullIdentifierNeverLocked() {
        LoginRateLimiter limiter = new LoginRateLimiter(1, 60_000L);
        assertFalse(limiter.isLocked(null));
        limiter.onSuccess(null);   // 不应抛异常
    }

    @Test
    void invalidConfigFallsBackToDefaults() {
        // 非法配置兜底为 5 次 / 600 秒，避免配错导致永不限流
        LoginRateLimiter limiter = new LoginRateLimiter(0, 0);
        for (int i = 0; i < 4; i++) {
            assertEquals(0L, limiter.onFailure("u"));
        }
        assertTrue(limiter.onFailure("u") > 0);
    }
}
