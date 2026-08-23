package com.tfyai.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SQL 注入特征检测与净化（纵深防御层）单元测试。
 */
class SqlSafetyTest {

    @Test
    void sanitizeNullReturnsEmpty() {
        assertEquals("", SqlSafety.sanitize(null));
        assertEquals("", SqlSafety.sanitize(""));
    }

    @Test
    void sanitizeKeepsNormalText() {
        assertEquals("你好，塔菲喵~", SqlSafety.sanitize("你好，塔菲喵~"));
        assertEquals("hello world 123", SqlSafety.sanitize("hello world 123"));
    }

    @Test
    void sanitizeStripsControlCharacters() {
        assertEquals("ab", SqlSafety.sanitize("a\u0000b"));
        assertEquals("ab", SqlSafety.sanitize("a\u001Fb"));
        // 正常换行/回车/制表符保留
        assertEquals("a\nb\tc", SqlSafety.sanitize("a\nb\tc"));
    }

    @Test
    void sanitizeNeutralizesInjectionMarks() {
        String dirty = "x'; drop table user; --";
        String clean = SqlSafety.sanitize(dirty);
        assertNotNull(clean);
        String low = clean.toLowerCase();
        assertFalse(low.contains("drop table"), "危险关键字应被剔除: " + clean);
        assertFalse(clean.contains("'"), "半角单引号应被替换: " + clean);
        assertFalse(clean.contains("--"), "注释符应被剔除: " + clean);
    }

    @Test
    void sanitizeNeutralizesUnionSelect() {
        String clean = SqlSafety.sanitize("1 union select password_hash from user");
        String low = clean.toLowerCase();
        assertFalse(low.contains("union select"));
        assertFalse(low.contains("union  select") && low.contains("password_hash"));
    }

    @Test
    void isSuspiciousDetectsMarks() {
        assertTrue(SqlSafety.isSuspicious("x' OR '1'='1"));
        assertTrue(SqlSafety.isSuspicious("a; drop table user"));
        assertTrue(SqlSafety.isSuspicious("1 union select 1"));
        assertTrue(SqlSafety.isSuspicious("/* comment */"));
    }

    @Test
    void isSuspiciousAcceptsNormalText() {
        assertFalse(SqlSafety.isSuspicious("今天天气不错"));
        assertFalse(SqlSafety.isSuspicious("hello world"));
        assertFalse(SqlSafety.isSuspicious(null));
    }
}
