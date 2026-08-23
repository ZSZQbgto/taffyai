package com.tfyai.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 识别码编解码（登记序号从 0 起 + Luhn 校验位）单元测试。
 */
class UserIdCodecTest {

    @Test
    void formatCodeStartsFromZero() {
        // 第 1 个注册者：id=1 → regNo=0 → Luhn("0")=0 → "00"
        assertEquals("00", UserIdCodec.formatCode(1L));
        // 第 2 个注册者：id=2 → regNo=1 → Luhn("1")=8 → "18"
        assertEquals("18", UserIdCodec.formatCode(2L));
    }

    @Test
    void registrationNoRoundTrip() {
        assertEquals(0L, UserIdCodec.registrationNoFromId(1L));
        assertEquals(1L, UserIdCodec.idFromRegistrationNo(0L));
        assertEquals(42L, UserIdCodec.idFromRegistrationNo(41L));
        assertEquals(41L, UserIdCodec.registrationNoFromId(42L));
    }

    @Test
    void checkDigitMatchesLuhn() {
        assertEquals(0, UserIdCodec.checkDigit("0"));
        assertEquals(8, UserIdCodec.checkDigit("1"));
        // 经典卡号示例：7992739871 的 Luhn 校验位为 3
        assertEquals(3, UserIdCodec.checkDigit("7992739871"));
    }

    @Test
    void checkDigitRejectsNonDigits() {
        assertThrows(IllegalArgumentException.class, () -> UserIdCodec.checkDigit("12a"));
        assertThrows(IllegalArgumentException.class, () -> UserIdCodec.checkDigit(null));
        assertThrows(IllegalArgumentException.class, () -> UserIdCodec.checkDigit(""));
    }

    @Test
    void isValidVerifiesCheckDigit() {
        assertTrue(UserIdCodec.isValid("00"));
        assertTrue(UserIdCodec.isValid("18"));
        // 末位校验位不对 → 非法
        assertFalse(UserIdCodec.isValid("19"));
        assertFalse(UserIdCodec.isValid("01"));
        // 格式非法
        assertFalse(UserIdCodec.isValid(null));
        assertFalse(UserIdCodec.isValid(""));
        assertFalse(UserIdCodec.isValid("5"));       // 长度不足（至少登记序号+校验位两位）
        assertFalse(UserIdCodec.isValid("ab"));
        assertFalse(UserIdCodec.isValid("1 8"));
    }

    @Test
    void registrationNoFromCodeStripsCheckDigit() {
        assertEquals(0L, UserIdCodec.registrationNoFromCode("00"));
        assertEquals(1L, UserIdCodec.registrationNoFromCode("18"));
        assertEquals(26L, UserIdCodec.registrationNoFromCode("264"));
    }

    @Test
    void formatCodeAlwaysProducesValidCode() {
        for (long id = 1; id <= 500; id++) {
            String code = UserIdCodec.formatCode(id);
            assertTrue(UserIdCodec.isValid(code), "code 应始终合法: " + code);
            assertEquals(id, UserIdCodec.idFromRegistrationNo(UserIdCodec.registrationNoFromCode(code)));
        }
    }
}
