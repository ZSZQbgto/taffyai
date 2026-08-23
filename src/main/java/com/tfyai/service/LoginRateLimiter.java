package com.tfyai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流 / 锁定（V7）。
 * <p>按登录标识（昵称/识别码）记录连续失败次数与锁定时间，达到阈值后锁定一段时间，
 * 防止口令暴力破解。进程内实现（单实例足够，多实例建议改用 Redis）。</p>
 */
@Component
public class LoginRateLimiter {

    /** 连续失败次数达到该值后锁定。 */
    private final int maxFailures;
    /** 锁定时长（毫秒）。 */
    private final long lockMs;

    /** key=登录标识(小写) → 记录。 */
    private final Map<String, Record> store = new ConcurrentHashMap<>();

    public record Record(int failures, long lockedUntil) {
    }

    public LoginRateLimiter(@Value("${app.login.max-failures:5}") int maxFailures,
                            @Value("${app.login.lock-ms:600000}") long lockMs) {
        this.maxFailures = maxFailures > 0 ? maxFailures : 5;
        this.lockMs = lockMs > 0 ? lockMs : 600_000L;
    }

    /** 该标识当前是否被锁定（未过期）。 */
    public boolean isLocked(String identifier) {
        if (identifier == null) {
            return false;
        }
        Record r = store.get(normalize(identifier));
        return r != null && r.lockedUntil() > System.currentTimeMillis();
    }

    /** 登录失败：记录并返回剩余锁定毫秒数；达到阈值则锁定。 */
    public long onFailure(String identifier) {
        long now = System.currentTimeMillis();
        String key = normalize(identifier);
        Record r = store.get(key);
        int fails = (r == null ? 0 : r.failures()) + 1;
        long lockedUntil = fails >= maxFailures ? now + lockMs : 0;
        store.put(key, new Record(fails, lockedUntil));
        return fails >= maxFailures ? lockMs : 0;
    }

    /** 登录成功：清空记录。 */
    public void onSuccess(String identifier) {
        if (identifier != null) {
            store.remove(normalize(identifier));
        }
    }

    private String normalize(String s) {
        return s.trim().toLowerCase();
    }
}
