package com.tfyai.util;

import java.util.regex.Pattern;

/**
 * 用户识别码编解码器。
 * <p>识别码 = 「登记序号（从 0 起递增）」+「Luhn（mod-10）校验位」。
 * <ul>
 *   <li><b>登记序号从 0 开始</b>：第 1 个注册的雏草姬登记序号为 0（0 号雏草姬），第 2 个为 1，依此类推。</li>
 *   <li>物理 {@code user.id} 自增（起始 1），登记序号 {@code regNo = id - 1}。</li>
 *   <li>例：id=1 → regNo=0 → Luhn("0")=0 → code="00"（0 号雏草姬）；id=2 → regNo=1 → Luhn("1")=8 → code="18"。</li>
 *   <li>登录时校验校验位可拦截手误；去掉末位得登记序号，{@code id = regNo + 1} 用于查询。</li>
 * </ul>
 * 识别码一律由后端按登记序号分配，不接收前端手动输入的编号。
 */
public final class UserIdCodec {

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private UserIdCodec() {
    }

    /** 由物理 id（起始 1）得到登记序号（从 0 起递增）。 */
    public static long registrationNoFromId(Long id) {
        return id - 1L;
    }

    /** 由登记序号（从 0 起）还原物理 id。 */
    public static long idFromRegistrationNo(long registrationNo) {
        return registrationNo + 1L;
    }

    /** 计算数字串的 Luhn（mod-10）校验位（返回 0-9 的一位数字）。 */
    public static int checkDigit(String number) {
        if (number == null || !DIGITS.matcher(number).matches() || number.isEmpty()) {
            throw new IllegalArgumentException("识别码基数必须是纯数字字符串");
        }
        int sum = 0;
        boolean doubleIt = true; // 从最右侧一位之前开始翻倍
        for (int i = number.length() - 1; i >= 0; i--) {
            int d = number.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return (10 - (sum % 10)) % 10;
    }

    /** 由物理 id 生成完整识别码（登记序号 + 校验位）。 */
    public static String formatCode(Long id) {
        long regNo = registrationNoFromId(id);
        String base = String.valueOf(regNo);
        return base + checkDigit(base);
    }

    /**
     * 校验识别码格式与校验位是否合法。
     * <p>登记序号应为非负、末位等于校验位；登记序号 0 时 code 形如 "00"。</p>
     */
    public static boolean isValid(String code) {
        if (code == null || !DIGITS.matcher(code).matches() || code.length() < 2) {
            return false;
        }
        String base = code.substring(0, code.length() - 1);
        if (!DIGITS.matcher(base).matches()) {
            return false;
        }
        char last = code.charAt(code.length() - 1);
        return (char) ('0' + checkDigit(base)) == last;
    }

    /** 由识别码还原登记序号（去掉末位校验位后的数字部分）。 */
    public static long registrationNoFromCode(String code) {
        return Long.parseLong(code.substring(0, code.length() - 1));
    }
}
