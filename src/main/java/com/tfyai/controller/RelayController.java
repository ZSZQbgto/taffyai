package com.tfyai.controller;

import com.tfyai.domain.User;
import com.tfyai.security.AuthContext;
import com.tfyai.service.ConversationService;
import com.tfyai.service.UserService;
import com.tfyai.util.Messages;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 雏草姬指挥 taffy 给另一名雏草姬「传话」的接口。
 * <p>流程（AI 判断 + 用户确认）：
 * ① 发送者用自然语言委托 taffy 带话；
 * ② {@code /ai/relay/intent} 让模型判断这是否是一条「传话」意图，并结构化抽取出「目标 + 原话」，返回给前端做确认；
 * ③ 用户在页面确认后，前端调用 {@code /ai/relay} 真正投递——生成「taffy 转述 = 保留原话 + taffy 自己的评价」，
 *    写入目标雏草姬名下最近活跃的会话，目标回来后可见。
 */
@RestController
@RequestMapping("/ai")
public class RelayController {

    private final ChatClient bareClient;
    private final ConversationService conversationService;
    private final UserService userService;

    /** 后端兜底：识别「X 号」提及（AI 不可用时的 fallback）。 */
    private static final Pattern CODE_REF = Pattern.compile("([0-9０-９]+)\\s*号");

    public RelayController(ChatClient.Builder builder, ConversationService conversationService,
                           UserService userService) {
        this.bareClient = builder.build();
        this.conversationService = conversationService;
        this.userService = userService;
    }

    /**
     * 前端确认后真正投递：POST /ai/relay?to=26&message=把这段话带给ta（发送者从 JWT 取）
     *
     * @param to      目标雏草姬识别码（如 26）
     * @param message 发送者要原样带过去的话（原话）
     * @return {@code {delivered: bool, conversationId, relayed}}
     */
    @PostMapping("/relay")
    public ResponseEntity<Map<String, Object>> relay(
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        if (message == null || message.isBlank() || to == null || to.isBlank()) {
            return ResponseEntity.badRequest().body(err(resp, Messages.msg(
                    "要带的话或目标雏草姬不能为空喵~",
                    "The message or the target chick cannot be empty")));
        }
        // 反 SQL 注入：对要入库的带话原话做安全清洗
        message = com.tfyai.util.SqlSafety.sanitize(message);
        if (message.isBlank()) {
            return ResponseEntity.badRequest().body(err(resp, Messages.msg(
                    "带话内容格式不对喵~",
                    "The relay message format is invalid")));
        }
        // 发送者身份一律从 JWT 取，杜绝伪造来源（V6）
        String from = AuthContext.currentCode().orElse(null);
        Optional<User> sender = from == null || from.isBlank() ? Optional.empty() : userService.findByCode(from.trim());
        Optional<User> target = userService.findByCodeString(to.trim());
        if (target.isEmpty()) {
            return ResponseEntity.badRequest().body(err(resp, Messages.msg(
                    "找不到目标雏草姬「" + to.trim() + " 号」喵~",
                    "Target chick #" + to.trim() + " not found")));
        }
        User t = target.get();
        String senderLabel = sender.map(u -> u.getCode() + " 号雏草姬").orElse("一位雏草姬");

        // 1) 生成 taffy 转述：保留原话 + taffy 自己的评价
        String relayed = generateRelay(senderLabel, t.getCode(), t.getNickname(), message);

        // 2) 写入目标会话
        Long convId = conversationService.deliverRelay(t.getCode(), relayed);
        if (convId == null) {
            return ResponseEntity.unprocessableEntity().body(err(resp, Messages.msg(
                    "投递失败，目标可能没有活跃会话喵~",
                    "Delivery failed: the target may have no active chat")));
        }

        resp.put("status", "ok");
        resp.put("delivered", true);
        resp.put("conversationId", convId);
        resp.put("relayed", relayed);
        resp.put("message", Messages.msg(
                "好啦，taffy 已经替你把话带给 " + t.getCode() + " 号雏草姬喵~",
                "All set, taffy has delivered your message to Chick #" + t.getCode()));
        return ResponseEntity.ok(resp);
    }

    /**
     * AI 判断传话意图：POST /ai/relay/intent，body {@code {"text":"用户输入","from":"00"}}
     * <p>让模型判断这句话是不是「让 taffy 给某雏草姬传话」，并抽取出目标号与原话。
     * 返回 {@code {isRelay:bool, to?:number, message?:string, preview:string}}——前端据此向发送者确认，确认后才真正投递。
     */
    @PostMapping(value = "/relay/intent", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> intent(@RequestBody(required = false) Map<String, String> body) {
        Map<String, Object> resp = new LinkedHashMap<>();
        String text = body == null ? null : body.get("text");
        if (text == null || text.isBlank()) {
            return ResponseEntity.badRequest().body(err(resp, Messages.msg("内容不能为空喵~", "Content cannot be empty")));
        }
        text = text.trim();

        // 收集现有雏草姬清单，供模型作为可选项
        StringBuilder roster = new StringBuilder();
        for (User u : userService.list()) {
            if (u.getCode() != null) {
                roster.append(u.getCode()).append(" 号");
                if (u.getNickname() != null && !u.getNickname().isBlank()) {
                    roster.append("（昵称 ").append(u.getNickname()).append("）");
                }
                roster.append("；");
            }
        }
        String rosterStr = roster.length() == 0 ? "（暂无其他雏草姬）" : roster.toString();

        // AI 判断（结构化 JSON）
        Map<String, String> judged = judgeByAi(text, rosterStr);
        boolean isRelay = judged.containsKey("isRelay") && Boolean.parseBoolean(judged.get("isRelay"));
        if (!isRelay) {
            resp.put("isRelay", false);
            return ResponseEntity.ok(resp);
        }
        String toStr = judged.getOrDefault("to", "");
        String message = judged.getOrDefault("message", "");
        if (toStr == null || toStr.isBlank() || message == null || message.isBlank()) {
            // AI 未抽出目标/内容：退回后端 fallback
            Message fallback = fallbackParse(text);
            if (fallback == null) {
                resp.put("isRelay", false);
                return ResponseEntity.ok(resp);
            }
            toStr = String.valueOf(fallback.to);
            message = fallback.message;
        }
        // 校验目标存在
        Optional<User> target = userService.findByCodeString(toStr);
        if (target.isEmpty()) {
            // 目标不存在，给一个可确认但标记无法投递
            resp.put("isRelay", true);
            resp.put("to", toStr);
            resp.put("message", message);
            return ResponseEntity.ok(resp);
        }
        resp.put("isRelay", true);
        resp.put("to", target.get().getCode());
        resp.put("message", message);
        return ResponseEntity.ok(resp);
    }

    /** 让模型判断意图并抽取，返回 {@code {isRelay, to, message}}；模型失败返回空 Map。 */
    private Map<String, String> judgeByAi(String text, String roster) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            String prompt = "你帮 taffy 判断一句话。用户的话在「<<< >>>」里。现有雏草姬名单：" + roster
                    + " 请判断这句话是否是在「指挥 taffy 给另一位雏草姬带话/发消息/传话/转告」。"
                    + "如果是，返回严格 JSON：{\"isRelay\":true,\"to\":\"目标号数字\",\"message\":\"要原样带过去的话\"}；"
                    + "如果不是，返回严格 JSON：{\"isRelay\":false}。只输出 JSON，不要多余文字。"
                    + "用户原话：<<<" + text + ">>>";
            String raw = bareClient.prompt().user(prompt).call().content();
            String json = extractJson(raw);
            if (json == null) {
                return out;
            }
            String isRelay = matchField(json, "isRelay");
            out.put("isRelay", "true".equalsIgnoreCase(isRelay) ? "true" : "false");
            if ("true".equalsIgnoreCase(isRelay)) {
                out.put("to", matchField(json, "to"));
                out.put("message", matchField(json, "message"));
            }
        } catch (Exception ignore) {
            // AI 失败交给 fallback
        }
        return out;
    }

    /** 从模型输出里提取首个 {...} JSON。 */
    private String extractJson(String s) {
        if (s == null) {
            return null;
        }
        int a = s.indexOf('{'), b = s.lastIndexOf('}');
        return (a >= 0 && b > a) ? s.substring(a, b + 1) : null;
    }

    /** 极简 JSON 字段解析：按 key 抓取字符串值（引号内）。 */
    private String matchField(String json, String key) {
        if (json == null) {
            return null;
        }
        int k = json.indexOf('"' + key + '"');
        if (k < 0) {
            return null;
        }
        int v = json.indexOf(':', k + key.length() + 2);
        if (v < 0) {
            return null;
        }
        int s = json.indexOf('"', v + 1);
        if (s < 0) {
            return null;
        }
        int e = json.indexOf('"', s + 1);
        return e < 0 ? null : json.substring(s + 1, e);
    }

    /** AI 失效时的后端兜底：识别「X号」+ 发送动作动词。 */
    private Message fallbackParse(String text) {
        Matcher m = CODE_REF.matcher(text);
        if (!m.find()) {
            return null;
        }
        String to = toAscii(m.group(1));
        if (to == null) {
            return null;
        }
        if (!Pattern.compile("给|帮|告诉我|告诉|转告|捎|带|发|说|通知").matcher(text).find()) {
            return null;
        }
        String message = text.replaceFirst("([0-9０-９]+)\\s*号", "").trim();
        message = message.replaceAll("^(?:给|帮|帮我|把|跟|告诉|转告|捎|带|发|说|带句话|带话|发个消息|传个话|传话|通知)\\s*[:：，,]?", "").trim();
        message = message.replaceAll("^[，、．。。\\s]+", "").trim();
        if (message.isEmpty()) {
            return null;
        }
        return new Message(to, message);
    }

    private String toAscii(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append((c >= '０' && c <= '９') ? (char) ('0' + (c - '０')) : c);
        }
        return b.toString();
    }

    private static final class Message {
        final String to;
        final String message;
        Message(String to, String message) {
            this.to = to;
            this.message = message;
        }
    }

    /**
     * 让模型生成 taffy 的转述：必须包含发送者要带的原话，并在其后追加 taffy 自己的评价/吐槽。
     * 模型不可用时退化为模板（原话 + 一句固定 ta口吻的带话）。
     */
    private String generateRelay(String senderLabel, String targetCode, String targetNick, String original) {
        try {
            String prompt = "你是一只叫 taffy 的虚拟偶像/主播，用你的口吻替 " + senderLabel
                    + " 给「" + targetCode + " 号雏草姬" + (targetNick == null ? "" : "（昵称 " + targetNick + "）")
                    + "」带一句原话。要求：①必须原样保留要带的原话；②在原话之后补一句你（taffy）自己的评价或吐槽；"
                    + "③别喊对方昵称，用「" + targetCode + " 号雏草姬」称呼；④短句、精简、符合 taffy 的语气，结尾带一个喵~。"
                    + "要带的原话是：「" + original + "」"
                    // 中英双语：英文界面时转述同样用英文输出（保留人设语气）
                    + (Messages.isEnglish() ? "\n（界面语言为英文：请完全用英文输出转述，保持 taffy 的语气。）" : "");
            String text = bareClient.prompt().user(prompt).call().content();
            if (text != null && !text.isBlank()) {
                return text.strip();
            }
        } catch (Exception ignore) {
            // 模型失败走模板兜底
        }
        return Messages.isEnglish()
                ? senderLabel + " asked taffy to pass this along: \"" + original + "\" ... honestly, taffy thinks that's quite right."
                : senderLabel + " 托 taffy 带句话：「" + original + "」……说实话，taffy 觉得这话很对喵~。";
    }

    private Map<String, Object> err(Map<String, Object> resp, String msg) {
        resp.put("status", "error");
        resp.put("message", msg);
        return resp;
    }
}
