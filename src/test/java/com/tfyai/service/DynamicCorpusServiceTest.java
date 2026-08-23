package com.tfyai.service;

import com.tfyai.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 动态对话语料池（脱敏收集）单元测试。
 */
class DynamicCorpusServiceTest {

    private UserService userService;
    private DynamicCorpusService service;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        User u = new User();
        u.setId(2L);
        u.setCode("18");
        u.setNickname("小明");
        u.setRealName("张明");
        u.setPhone("13800138000");
        u.setEmail("xiaoming@example.com");
        when(userService.list()).thenReturn(List.of(u));
        service = new DynamicCorpusService(userService);
    }

    @Test
    void anonymizeReplacesIdentificationCode() {
        String out = service.anonymize("18号雏草姬说你好喵");
        assertTrue(out.contains("〈一位雏草姬〉"));
        assertFalse(out.contains("18号"));
    }

    @Test
    void anonymizeReplacesNicknameAndRealName() {
        assertTrue(service.anonymize("小明今天很开心").contains("〈昵称〉"));
        assertTrue(service.anonymize("张明也来了").contains("〈姓名〉"));
    }

    @Test
    void anonymizeReplacesPhoneAndEmail() {
        assertTrue(service.anonymize("打给我 13800138000 这个电话").contains("〈昵称〉"));
        assertTrue(service.anonymize("邮箱是 xiaoming@example.com").contains("〈昵称〉"));
    }

    @Test
    void anonymizeReplacesBareCodeNumber() {
        // 泛化兜底：未登记用户的裸编号「3号」也要被占位
        String out = service.anonymize("收到 3号 的消息了");
        assertTrue(out.contains("〈一位雏草姬〉"));
    }

    @Test
    void anonymizeBlankReturnsEmpty() {
        assertEquals("", service.anonymize(null));
        assertEquals("", service.anonymize("   "));
    }

    @Test
    void addMessageStoresAnonymizedSnapshot() {
        service.addMessage(1L, "18号雏草姬喜欢吃糖");
        service.addMessage(1L, "   ");        // 空白消息忽略
        service.addMessage(null, "x");        // 空会话 id 忽略
        service.addMessage(2L, null);         // 空内容忽略

        assertEquals(1, service.size());
        List<String> snap = service.snapshot();
        assertEquals(1, snap.size());
        assertTrue(snap.get(0).contains("〈一位雏草姬〉"));
    }

    @Test
    void removeConversationDropsItsCorpus() {
        service.addMessage(1L, "会话一的内容");
        service.addMessage(2L, "会话二的内容");
        assertEquals(2, service.size());

        assertTrue(service.removeConversation(1L));
        assertEquals(1, service.size());
        assertFalse(service.removeConversation(1L), "重复删除应返回 false");
        assertFalse(service.removeConversation(null));

        service.clearAll();
        assertEquals(0, service.size());
    }
}
