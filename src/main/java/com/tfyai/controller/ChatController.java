package com.tfyai.controller;

import com.tfyai.memory.MysqlChatMemoryRepository;
import com.tfyai.domain.User;
import com.tfyai.security.AuthContext;
import com.tfyai.service.ConversationService;
import com.tfyai.service.SuperXiaofeiPromptService;
import com.tfyai.service.TaffyPromptService;
import com.tfyai.service.UserService;
import com.tfyai.util.Messages;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 对话接口（taffy 主对话）。
 * <p>依据 ace-taffy 语料复刻的 taffy 人设（{@code persona/taffy.txt}），并支持：
 * <ul>
 *   <li><b>用户针对性调教</b>：传 {@code userId}（识别码，如 00/18）后，按档案自然带出「N 号雏草姬」的身份/爱好/生日等；</li>
 *   <li><b>语料向量引导</b>：按问题从进程内向量索引召回 taffy 语料片段注入提示词；</li>
 *   <li><b>对话记忆</b>：MySQL 持久化、按会话 conversationId 隔离。</li>
 * </ul>
 */
@RestController
@RequestMapping("/ai")
public class ChatController {

    private final ChatClient chatClient;
    private final MessageWindowChatMemory memory;
    private final TaffyPromptService promptService;
    private final SuperXiaofeiPromptService superXiaofeiPromptService;
    private final ConversationService conversationService;
    private final UserService userService;

    /** 识别雏草姬提及：匹配「第26号」「26号」「26号雏草姬」（容忍空格/全角数字），N 为登记序号。 */
    private static final Pattern USER_REF =
            Pattern.compile("第?[（(]?([０-９0-9]+)[)）]?\\s*号\\s*(?:雏草姬|小菲)?");

    public ChatController(ChatClient.Builder builder, MysqlChatMemoryRepository chatMemoryRepository,
                          TaffyPromptService promptService, SuperXiaofeiPromptService superXiaofeiPromptService,
                          ConversationService conversationService, UserService userService) {
        // 大窗口：对话记忆由 DB 全量持久化；窗口设大避免 Spring AI 的 MessageWindowChatMemory
        // 对历史整段裁剪，使 MysqlChatMemoryRepository.saveAll 能用「已存条数」做增量追加、不重复入库。
        this.memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(chatMemoryRepository)
                .maxMessages(1_000_000)
                .build();
        // 注意：不设置 defaultSystem，system 在每轮按「基础人设 + 用户调教 + 向量语料」动态组装
        this.chatClient = builder
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();
        this.promptService = promptService;
        this.superXiaofeiPromptService = superXiaofeiPromptService;
        this.conversationService = conversationService;
        this.userService = userService;
    }

    /**
     * AI 对话（单次）：GET/POST /ai/chat?conversationId=1&q=hello[&crossUser=26]（识别码从 JWT 取）
     *
     * @param q             用户问题
     * @param conversationId 会话ID（可选，对应 conversation 表主键）
     * @param crossUser      跨用户联动目标识别码（可选；也可省略，代码会从 q 里自动识别「N 号雏草姬」）
     */
    @RequestMapping(method = {RequestMethod.GET, RequestMethod.POST}, value = "/chat")
    public ResponseEntity<Map<String, String>> chat(
            @RequestParam(defaultValue = "你好，请介绍一下自己") String q,
            @RequestParam(defaultValue = "default") String conversationId,
            @RequestParam(required = false) String crossUser) {
        String userId = currentCodeOrNull();
        String answer = doChat(q, conversationId, userId,
                buildCrossUserContext(q, userId, crossUser));
        return ResponseEntity.ok(Map.of("question", q, "answer", answer));
    }

    /**
     * 流式对话（SSE）：GET/POST /ai/chat/stream?conversationId=1&userId=18&q=hello[&crossUser=26][&mode=super]
     *
     * @param mode 聊天模式：默认空值=taffy 主对话；mode=super 时以「超级小菲」人设对话（仅登录用户可用）
     */
    @RequestMapping(method = {RequestMethod.GET, RequestMethod.POST}, value = "/chat/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStream(@RequestParam(defaultValue = "你好，请介绍一下自己") String q,
                                   @RequestParam(defaultValue = "default") String conversationId,
                                   @RequestParam(required = false) String crossUser,
                                   @RequestParam(required = false) String mode) {
        String userId = currentCodeOrNull();
        boolean isGuest = userId == null || userId.isBlank();
        String crossUserContext = isGuest ? null : buildCrossUserContext(q, userId, crossUser);
        String system;
        boolean superMode = "super".equalsIgnoreCase(mode);
        if (superMode) {
            if (isGuest) {
                // 游客不允许超级小菲模式，回退 taffy 游客引导
                system = promptService.buildGuestChatSystem(q);
            } else {
                system = superXiaofeiPromptService.buildSystem(userId);
            }
        } else {
            system = isGuest ? promptService.buildGuestChatSystem(q) : promptService.buildSystem(userId, q, crossUserContext);
        }
        // 中英双语：英文界面时要求 AI 以英文作答（人设语气不变）
        system = Messages.langDirective(system);
        return chatClient.prompt()
                .system(system)
                .user(q)
                .advisors(advisors -> advisors.param(ChatMemory.CONVERSATION_ID, conversationId))
                .stream().content();
    }

    private String doChat(String q, String conversationId, String userId, String crossUserContext) {
        boolean isGuest = userId == null || userId.isBlank();
        // 游客私聊：每一句回应都引导登录/注册；英文界面追加「用英文回复」指令
        String system = isGuest ? promptService.buildGuestChatSystem(q) : promptService.buildSystem(userId, q, crossUserContext);
        system = Messages.langDirective(system);
        return chatClient.prompt()
                .system(system)
                .user(q)
                .advisors(advisors -> advisors.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call().content();
    }

    /**
     * 解析跨用户联动目标：优先取显式 {@code crossUser} 参数；否则从问题文本识别所有被提及的雏草姬
     * （数字编号「N 号」或昵称），自动定位目标用户并生成其近期对话摘要；目标不存在或用户无内容返回 null。
     * 若问句同时提到多个用户，会合并多个目标摘要一起注入。
     */
    private String buildCrossUserContext(String q, String currentUserIdCode, String crossUser) {
        // 仅限已登录用户使用跨用户联动：匿名调用无法读取他人对话摘要，避免越权数据泄露
        if (currentUserIdCode == null || currentUserIdCode.isBlank()) {
            return null;
        }
        // 1) 显式传参的识别码（完整 code，含校验位）
        if (crossUser != null && !crossUser.isBlank()) {
            return conversationService.crossUserDigest(crossUser.trim(), 2, 8);
        }
        if (q == null || q.isBlank()) {
            return null;
        }
        Long selfId = resolveCurrentUserId(currentUserIdCode);
        Set<Long> resolved = new HashSet<>();   // 去重且排除自己
        List<String> targets = new ArrayList<>();

        // 2) 按「N 号」定位：N 是雏草姬的识别码本身（code，如 00/18/26），直接匹配 code 字段
        Matcher m = USER_REF.matcher(q);
        while (m.find()) {
            String spoken = m.group(1);   // 可能含全角数字
            String digits = toAscii(spoken);
            if (digits == null || digits.isEmpty()) {
                continue;
            }
            Optional<User> u = userService.findByCodeString(digits);
            if (u.isPresent() && (selfId == null || !selfId.equals(u.get().getId()))) {
                if (resolved.add(u.get().getId())) {
                    targets.add(u.get().getCode());
                }
            }
        }

        // 3) 按昵称定位（文本里出现的非「号」非「雏草姬」词，反向匹配所有用户昵称）
        for (User u : userService.list()) {
            if (selfId != null && selfId.equals(u.getId())) {
                continue;               // 不关联提问者自己
            }
            String nick = u.getNickname();
            if (nick == null || nick.isBlank()) {
                continue;
            }
            // 昵称是普通词时可能误匹配，至少长度≥2 且确实出现在问句里
            if (nick.length() >= 2 && q.contains(nick) && resolved.add(u.getId())) {
                targets.add(u.getCode());
            }
        }

        if (targets.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (String code : targets) {
            String digest = conversationService.crossUserDigest(code, 2, 8);
            if (digest != null) {
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append(digest);
            }
        }
        return sb.toString();
    }

    /** 解析当前提问者识别码（完整 code）→ 用户 id；无或无效返回 null。 */
    private Long resolveCurrentUserId(String currentUserIdCode) {
        if (currentUserIdCode == null || currentUserIdCode.isBlank()) {
            return null;
        }
        return userService.findByCode(currentUserIdCode.trim()).map(User::getId).orElse(null);
    }

    /**
     * 从安全上下文（JWT）解析当前登录用户的识别码；未登录返回 null。
     * 身份一律以后端签发/验证的令牌为准，前端传入的 userId 参数不再被信任（V6 修复）。
     */
    private String currentCodeOrNull() {
        return AuthContext.currentCode().orElse(null);
    }

    /** 数字串（可含全角数字）→ 半角 ASCII 数字串；不合法返回 null。 */
    private String toAscii(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '０' && c <= '９')) {
                b.append((char) ('0' + (c - '０')));
            } else if (c >= '0' && c <= '9') {
                b.append(c);
            } else {
                return null;
            }
        }
        return b.toString();
    }

    /** 清空指定会话的对话记忆：POST /ai/memory/clear?conversationId=1 */
    @PostMapping("/memory/clear")
    public ResponseEntity<Map<String, String>> clearMemory(
            @RequestParam(defaultValue = "default") String conversationId) {
        memory.clear(conversationId);
        return ResponseEntity.ok(Map.of("status", "cleared", "conversationId", conversationId));
    }
}
