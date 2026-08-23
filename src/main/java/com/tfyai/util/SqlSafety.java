package com.tfyai.util;

/**
 * 输入安全工具：SQL 注入（纵深防御）与基础输入清洗。
 * <p>MyBatis 已全程使用 {@code #{} } 预编译占位符（天然防注入），本工具作为额外一层纵深防御，
 * 用于需要入库/下发的用户自由文本，剔除 SQL 注入特征与危险控制字符，降低被注入或解析被篡改的风险。
 */
public final class SqlSafety {

    private SqlSafety() {
    }

    /** SQL 注入特征片段（不区分大小写匹配）。 */
    private static final String[] SQL_MARKS = {
            "' ",   // 单引号开短语
            "\" ",
            "'",    // 单引号
            "--",   // 注释
            "/*",   // 注释
            ";",    // 语句分隔
            "union select", "union all select",
            "insert into", "delete from", "drop table", "alter table", "update ", "create table",
            " or 1=1", " and 1=1", "0x", "char(", "version(", "concat("
    };

    /** 危险控制字符：换行/回车/制表之外的控制符一并剔除，避免注入不可见字节。 */
    private static final String CONTROL_RE = "[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]";

    /**
     * 清洗用户自由文本：剔除控制字符；若含明显 SQL 注入特征（引号/注释/危险关键字），
     * 将其整体替换为安全占位（宁可多过滤，不放过可疑内容）。
     *
     * @param input 原始输入
     * @return 清洗后的文本（永不返回 null）
     */
    public static String sanitize(String input) {
        if (input == null) {
            return "";
        }
        String s = input.replaceAll(CONTROL_RE, "");
        for (String mark : SQL_MARKS) {
            if (s.toLowerCase().contains(mark.toLowerCase())) {
                // 命中注入特征：剔除整段危险内容（替换为安全占位），并去除可能残留的引号/注释/分号
                s = s.replace("'", "\u2019").replace("\"", "\u201C");  // 单双引号转成全角引号
                s = s.replace("--", "").replace("/*", "").replace(";", "，");
                s = s.replaceAll("(?i)union\\s+(all\\s+)?select|insert\\s+into|delete\\s+from|drop\\s+table|alter\\s+table|update\\s+|create\\s+table", " ");
                break;
            }
        }
        return s;
    }

    /** 是否明显包含 SQL 注入特征（供接口拒绝可疑请求用）。 */
    public static boolean isSuspicious(String input) {
        if (input == null) {
            return false;
        }
        String low = input.toLowerCase();
        for (String mark : SQL_MARKS) {
            if (low.contains(mark.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
