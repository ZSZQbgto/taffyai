package com.tfyai.controller;

import com.tfyai.domain.ChatMessage;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.security.AuthContext;
import com.tfyai.service.TaffyPromptService;
import com.tfyai.service.UserService;
import com.tfyai.util.Messages;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 塔菲主动发消息接口（配合前端「60s 无输入 → 20% 概率」的主动互动）。
 * <p>设计要点：
 * <ul>
 *   <li>根据当前会话的历史上下文，生成一条「有关上文、且能引出下文」的主动消息；</li>
 *   <li>仅在这个用户「在线」后端状态为真时才允许生成（与在线状态功能搭配）；</li>
 *   <li>生成的主动消息作为 {@code ASSISTANT} 消息写入 {@code chat_message}，前端展示后下一次对话仍可衔接；</li>
 *   <li>使用不含记忆切面的裸 {@link ChatClient} 调用，避免把一次假想用户轮次污染进上下文记忆。</li>
 * </ul>
 */
@RestController
@RequestMapping("/ai")
public class ProactiveController {

    /** 参考的最大历史消息条数（取最近若干轮）。 */
    private static final int MAX_HISTORY = 12;

    private final ChatClient bareClient;
    private final TaffyPromptService promptService;
    private final ChatMessageMapper chatMessageMapper;
    private final UserService userService;
    private final com.tfyai.service.ConversationService conversationService;

    public ProactiveController(ChatClient.Builder builder, TaffyPromptService promptService,
                               ChatMessageMapper chatMessageMapper, UserService userService,
                               com.tfyai.service.ConversationService conversationService) {
        // 裸 ChatClient：不给记忆切面，主动消息的上下文由「历史片段 + 指令」显式给出
        this.bareClient = builder.build();
        this.promptService = promptService;
        this.chatMessageMapper = chatMessageMapper;
        this.userService = userService;
        this.conversationService = conversationService;
    }

    /**
     * 塔菲主动发起一条消息：POST /ai/proactive?conversationId=1&userId=18
     *
     * @return {@code {message: "..."}}；若用户不在线返回 409；无会话历史返回 400。
     */
    @PostMapping("/proactive")
    public ResponseEntity<Map<String, Object>> proactive(
            @RequestParam(defaultValue = "default") String conversationId) {
        // 身份从 JWT 解析；未登录返回 401（本接口需认证）
        String userId = AuthContext.currentCode().orElse(null);
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.status(401)
                    .body(Map.of("status", "error", "message", Messages.msg("请先登录", "Please log in first")));
        }

        // 与在线状态搭配：仅当该登录用户当前「在线」时才允许塔菲主动打扰
        if (!userService.isOnline(userId)) {
            return ResponseEntity.status(409)
                    .body(Map.of("status", "error", "message", Messages.msg(
                            "该雏草姬当前不在线，塔菲先不打扰了",
                            "This chick is offline right now, taffy won't disturb her")));
        }

        Long cid = parseId(conversationId);
        List<ChatMessage> history = cid == null ? List.of() : chatMessageMapper.findByConversationId(cid);
        // 过滤出用户消息作为「上文」，若毫无内容则无法引出下文
        List<ChatMessage> userMsgs = history.stream()
                .filter(m -> "USER".equalsIgnoreCase(m.getMessageType()))
                .toList();
        if (userMsgs.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("status", "error", "message", Messages.msg(
                            "会话还没有聊过，塔菲不知道从哪开喵~",
                            "This chat has no messages yet, taffy doesn't know where to start")));
        }

        // 中英双语：英文界面时提示词追加「用英文回复」指令，任务说明同步切英文
        String system = Messages.langDirective(promptService.buildSystem(userId, "塔菲主动找雏草姬聊天"));
        String question = buildProactiveQuestion(history);

        String text;
        try {
            text = bareClient.prompt()
                    .system(system)
                    .user(question)
                    .call().content();
        } catch (Exception e) {
            return ResponseEntity.status(500)
                    .body(Map.of("status", "error", "message", Messages.msg("生成失败：", "Generation failed: ") + e.getMessage()));
        }
        if (text == null || text.isBlank()) {
            return ResponseEntity.status(502)
                    .body(Map.of("status", "error", "message", Messages.msg(
                            "塔菲沉默了一下……什么都没说喵~",
                            "taffy fell silent for a moment... and said nothing")));
        }
        text = text.strip();

        // 持久化为 ASSISTANT 消息，前端轮询刷新后可见并衔接下一轮
        if (cid != null) {
            if (!conversationService.isOwner(cid, userId)) {
                return ResponseEntity.status(403)
                        .body(Map.of("status", "error", "message", Messages.msg(
                                "只能在自己名下的会话发起主动消息",
                                "Proactive messages can only be sent in your own chats")));
            }
            chatMessageMapper.insert(new ChatMessage(cid, "ASSISTANT", text, System.currentTimeMillis()));
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "ok");
        resp.put("message", text);
        return ResponseEntity.ok(resp);
    }

    /** 组装「根据上文主动引出新话题」的指令；英文界面同步输出英文任务说明。 */
    private String buildProactiveQuestion(List<ChatMessage> history) {
        StringBuilder sb = new StringBuilder();
        if (Messages.isEnglish()) {
            sb.append("===== Task of this round =====\n")
              .append("You are chatting with a chick who has been quiet for a while. Bring up a new topic proactively: ")
              .append("① the message must **follow the previous context** and relate to what was just discussed; ")
              .append("② end with **a hook that invites a reply** (a question / a small cliffhanger / an invitation to say more); ")
              .append("③ keep it to one~three short sentences, don't open something too big; ")
              .append("④ keep your usual tone: short, natural, a little narcissistic and playful; never call the user by nickname, address them as \"Chick #N\" (N = their code). ")
              .append("Output only what you want to say to them, without any explanation, prefix or numbering. Reply entirely in English.\n\n")
              .append("===== Recent conversation (continue from here) =====\n");
        } else {
            sb.append("===== 本轮任务 =====\n")
              .append("现在你正陪着一位雏草姬聊天，对方有一会儿没说话了。请主动挑起一个新话题：")
              .append("① 消息要**接着上文的内容**、和刚才聊的、说过的有关；")
              .append("② 结尾要**留一个能让对方接话的钩子**（抛问题 / 抛个小悬念 / 邀请对方多说一点）；")
              .append("③ 一句话到两三句即可，别铺太大；")
              .append("④ 语气照常：短句、自然、带一点点自恋和拿捏，不喊对方昵称，称呼 ta 为「N 号雏草姬」（N 替换为 ta 的编号）。")
              .append("只输出你要对对方说的话，不要任何解释、前缀或编号。\n\n")
              .append("===== 最近对话如下（供你续接）=====\n");
        }
        int from = Math.max(0, history.size() - MAX_HISTORY);
        for (int i = from; i < history.size(); i++) {
            ChatMessage m = history.get(i);
            String who = "USER".equalsIgnoreCase(m.getMessageType()) ? "雏草姬" : "taffy";
            sb.append(who).append("：").append(m.getContent()).append("\n");
        }
        return sb.toString();
    }

    private Long parseId(String s) {
        try {
            return Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
