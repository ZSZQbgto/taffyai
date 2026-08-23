package com.tfyai.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 前后端中英双语切换工具。
 * <p>语言判定优先级：{@code lang} 请求参数 &gt; {@code Accept-Language} 请求头（前端 fetch 拦截器统一附带）。
 * 控制器里所有面向用户的静态文案用 {@link #msg(String, String)} 给出中英文两套；
 * 需要 AI 以英文作答时，用 {@link #langDirective(String)} 在提示词末尾追加语言指令。</p>
 */
public final class Messages {

    private Messages() {
    }

    /** 当前请求是否使用英文界面；无 Web 上下文（如后台任务）一律按中文。 */
    public static boolean isEnglish() {
        HttpServletRequest req = currentRequest();
        if (req == null) {
            return false;
        }
        String lang = req.getParameter("lang");
        if (lang == null || lang.isBlank()) {
            lang = req.getHeader("Accept-Language");
        }
        if (lang == null) {
            return false;
        }
        return lang.trim().toLowerCase().startsWith("en");
    }

    /** 按当前请求语言返回对应文案：中文或英文。 */
    public static String msg(String zh, String en) {
        return isEnglish() ? en : zh;
    }

    /**
     * 英文界面时在 system 提示词末尾追加「用英文回复」的指令，保持人设与语气不变；
     * 中文界面原样返回。
     */
    public static String langDirective(String system) {
        if (!isEnglish()) {
            return system;
        }
        return system + "\n\n===== 语言要求 =====\n"
                + "The visitor is using the English interface. Please reply entirely in English "
                + "while strictly keeping your persona, tone and quirks.";
    }

    private static HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return (attrs instanceof ServletRequestAttributes sra) ? sra.getRequest() : null;
    }
}
