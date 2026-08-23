package com.tfyai.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 提示词注入防护（数据边界包裹）单元测试。
 */
class PromptGuardTest {

    @Test
    void wrapDataContainsBoundaryMarkers() {
        String wrapped = PromptGuard.wrapData("用户输入的内容");
        assertTrue(wrapped.contains("<data-boundary>"));
        assertTrue(wrapped.contains("DATA_START>>>"));
        assertTrue(wrapped.contains("<<<DATA_END"));
        assertTrue(wrapped.contains("用户输入的内容"));
    }

    @Test
    void wrapDataHandlesNull() {
        String wrapped = PromptGuard.wrapData(null);
        assertTrue(wrapped.contains("DATA_START>>>"));
    }

    @Test
    void wrapDataTruncatesOverlongInput() {
        String huge = "a".repeat(5000);
        String wrapped = PromptGuard.wrapData(huge);
        // 超长输入被截断到 4000 字符，防止提示词被撑爆
        assertTrue(wrapped.contains("a".repeat(4000)));
        assertFalse(wrapped.contains("a".repeat(4001)));
    }
}
