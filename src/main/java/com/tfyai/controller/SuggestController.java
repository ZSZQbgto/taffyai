package com.tfyai.controller;

import com.tfyai.config.PersonaProvider;
import com.tfyai.config.SuperXiaofeiProvider;
import com.tfyai.config.XiaofeiProvider;
import com.tfyai.util.Messages;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对话问候语注入接口。
 * <p>每条会话顶部固定的问候语，每次调用都让 AI 用对应人设（taffy / 超级小菲 / 小菲）
 * 现场生成一句不重样的问候（标题 + 副标题），刷新后仍是干净、贴合人设的欢迎语。
 * 不再包含任何「建议提问/预制问题」。</p>
 *
 * <p>GET /ai/suggestions?mode=taffy|super|xiaofei</p>
 * <p>成功：{@code {"welcome":{"title":"…","sub":"…"},"error":false}}</p>
 * <p>失败（AI 不可用/断连）：{@code {"welcome":null,"error":true}}</p>
 */
@RestController
@RequestMapping("/ai/suggestions")
public class SuggestController {

    private final ChatClient client;
    private final String taffyPersona;
    private final String superPersona;
    private final String xiaofeiPersona;

    public SuggestController(ChatClient.Builder builder,
                             PersonaProvider taffyProvider,
                             SuperXiaofeiProvider superXiaofeiProvider,
                             XiaofeiProvider xiaofeiProvider) {
        // 独立的无记忆 ChatClient：问候生成不进入任何会话历史
        this.client = builder.build();
        this.taffyPersona = taffyProvider.getPersona();
        this.superPersona = superXiaofeiProvider.getPersona();
        this.xiaofeiPersona = xiaofeiProvider.getPersona();
    }

    /**
     * 生成会话顶部固定问候语。
     *
     * @param mode taffy（默认，普通塔菲）/ super（超级小菲）/ xiaofei（小菲）
     * @return 欢迎语（标题 + 副标题）
     */
    @GetMapping
    public ResponseEntity<SuggestResp> suggestions(@RequestParam(name = "mode", defaultValue = "taffy") String mode) {
        String personaText;
        switch (mode == null ? "taffy" : mode.toLowerCase()) {
            case "super" -> personaText = superPersona;
            case "xiaofei" -> personaText = xiaofeiPersona;
            default -> personaText = taffyPersona;
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("你的一贯人设是：\n").append(personaText).append("\n\n");
        prompt.append("你是这道聊天页面的主人，请给来访者一句现场即兴的问候（不是固定套话）。按格式输出（竖线用英文 | 分隔）：\n")
              .append("标题：一句话，6~14 字，符合你的人设与口癖（可带喵~）；\n")
              .append("副标题：一句话说明，20 字内，亲切自然。\n\n")
              .append("严格按此格式输出（不要多余解释）：\n")
              .append("标题:<标题>|副标题:<副标题>");
        // 中英双语：英文界面时问候内容用英文输出（格式关键字仍为 标题/副标题，保证可解析）
        if (Messages.isEnglish()) {
            prompt.append("\n\n（界面语言为英文：标题与副标题的具体内容请完全用英文书写，保持你的人设与语气；格式关键字仍用“标题”“副标题”。）");
        }

        Welcome welcome = null;
        try {
            String raw = client.prompt().user(prompt.toString()).call().content();
            if (raw != null && !raw.isBlank()) {
                welcome = parseWelcome(raw);
            }
        } catch (Exception e) {
            // AI 异常：不给兜底文案，交由前端显示 taffy 风格「出问题了」提示
            return ResponseEntity.ok(SuggestResp.failure());
        }

        // 解析不出有效问候，同样交由前端处理
        if (welcome == null) {
            return ResponseEntity.ok(SuggestResp.failure());
        }
        return ResponseEntity.ok(new SuggestResp(welcome, false));
    }

    /** 从 AI 输出中解析欢迎语（标题/副标题）；缺失则返回 null 交由前端。 */
    private Welcome parseWelcome(String raw) {
        String title = null, sub = null;
        for (String line : raw.lines().toList()) {
            String t = line.trim();
            if (!t.contains("|")) continue;               // 问候行一定含分隔符
            for (String part : t.split("\\|")) {
                String p = part.trim();
                if (p.startsWith("标题")) {
                    title = p.replaceFirst("^标题\\s*[:：]?\\s*[-—]?\\s*", "").trim();
                } else if (p.startsWith("副标题")) {
                    sub = p.replaceFirst("^副标题\\s*[:：]?\\s*[-—]?\\s*", "").trim();
                }
            }
        }
        if (title == null || sub == null) return null;
        // 英文问候允许更长的字数上限（中文按字数，英文按词数自然更长）
        int titleMax = Messages.isEnglish() ? 60 : 20;
        int subMax = Messages.isEnglish() ? 120 : 60;
        if (title.length() > titleMax) title = title.substring(0, titleMax);
        if (sub.length() > subMax) sub = sub.substring(0, subMax);
        if (title.isBlank() || sub.isBlank()) return null;
        return new Welcome(title, sub);
    }

    /** 响应体：欢迎语；error=true 表示 AI 生成失败，前端显示 taffy 风格出错提示。 */
    public record SuggestResp(Welcome welcome, boolean error) {

        /** 生成失败/断连时的占位响应：不含任何欢迎文案，交由前端处理。 */
        static SuggestResp failure() {
            return new SuggestResp(null, true);
        }
    }

    /** 欢迎语：标题 + 副标题。 */
    public record Welcome(String title, String sub) {
    }
}
