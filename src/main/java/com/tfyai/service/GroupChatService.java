package com.tfyai.service;

import com.tfyai.domain.GroupMessage;
import com.tfyai.domain.User;
import com.tfyai.mapper.GroupMessageMapper;
import com.tfyai.util.SqlSafety;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 群聊业务：所有雏草姬共用的一个群 + 塔菲贯通全局的群消息。
 * <p>规则（即时回复，不再批量等待、不再自言自语）：
 * <ul>
 *   <li>雏草姬发一条群消息后，taffy <b>立即逐一回复</b>该条（不合并多条、不随机等 10~20 秒）；</li>
 *   <li>回复时用「<b>@N 号雏草姬</b>」明确称呼这条消息的发送人（N 为识别码）；</li>
 *   <li>对<b>同一个用户</b>，只回复其「回复生成开始前还存在的第一条」消息——生成期间该用户又发的
 *       后续消息一律不再逐一回（随这次回复一起覆盖），避免对同一人连续刷多条回复；</li>
 *   <li>发言间隔≤5 秒的新用户消息会被 {@link #sendUserMessage} 限流拒绝；</li>
 *   <li>群消息里 <b>@超级小菲</b> 时，由「超级小菲」（聪明版 8 岁）单独回答该条，taffy 让路。</li>
 * </ul>
 * <p><b>并发模型</b>：回复由有界队列 + 可配置大小的线程池执行（{@code app.group.reply.*}），
 * 不同雏草姬的回复可并行、同一人串行（{@code inFlightByUser} 原子认领保证）；队列满时丢弃的
 * 触发由 {@code GroupChatScheduler} 每 2 秒兜底泵补上。新消息落库后经 {@link GroupEventBroadcaster}
 * SSE 实时推送给前端。
 */
@Service
public class GroupChatService {

    private static final Logger log = LoggerFactory.getLogger(GroupChatService.class);

    /** 回复/取上下文时参考的近期消息条数。 */
    private static final int FETCH_LIMIT = 200;

    /** 雏草姬在群里两次发言的最小间隔（毫秒）：5 秒。 */
    private static final long MIN_USER_MESSAGE_INTERVAL_MS = 5_000L;

    /** 触发「超级小菲」回答的群消息提及标记。 */
    private static final String SUPER_MENTION = "@超级小菲";

    private final GroupMessageMapper groupMessageMapper;
    private final UserService userService;
    private final ChatClient bareClient;
    private final TaffyPromptService promptService;
    private final SuperXiaofeiPromptService superXiaofeiPromptService;
    private final GroupEventBroadcaster broadcaster;

    /** 每个雏草姬已「覆盖/回应过」的最新 USER 消息 id：其之前该用户的 USER 消息不再回。 */
    private final Map<Long, Long> coveredByUser = new ConcurrentHashMap<>();

    /** 正在为某雏草姬生成回复的标记（原子认领，保证同一用户同时至多一条回复在生成）。 */
    private final Map<Long, Boolean> inFlightByUser = new ConcurrentHashMap<>();

    /** 回复执行器：有界队列 + 可配线程池，队列满丢弃（调度泵兜底），防止任务无限积压。 */
    private final ExecutorService replyExecutor;

    public GroupChatService(GroupMessageMapper groupMessageMapper, UserService userService,
                            ChatClient.Builder builder, TaffyPromptService promptService,
                            SuperXiaofeiPromptService superXiaofeiPromptService,
                            GroupEventBroadcaster broadcaster,
                            @Value("${app.group.reply.pool-size:2}") int poolSize,
                            @Value("${app.group.reply.queue-capacity:64}") int queueCapacity) {
        this.groupMessageMapper = groupMessageMapper;
        this.userService = userService;
        this.bareClient = builder.build();
        this.promptService = promptService;
        this.superXiaofeiPromptService = superXiaofeiPromptService;
        this.broadcaster = broadcaster;
        int n = Math.max(1, poolSize);
        int cap = Math.max(1, queueCapacity);
        this.replyExecutor = new ThreadPoolExecutor(n, n, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(cap),
                r -> {
                    Thread t = new Thread(r, "taffy-group-reply");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.DiscardPolicy());   // 队列满丢弃：2 秒泵保证最终补上，不阻塞发言请求
    }

    @PreDestroy
    public void shutdown() {
        replyExecutor.shutdownNow();
    }

    /** 拉取群聊历史（升序），填充发送方标签。 */
    public List<GroupMessage> history(int limit) {
        return decorate(groupMessageMapper.selectRecent(Math.max(1, Math.min(limit, FETCH_LIMIT))));
    }

    /** 增量拉取某个 id 之后的新消息（供前端轮询）。 */
    public List<GroupMessage> after(Long afterId, int limit) {
        if (afterId == null || afterId < 0) {
            return List.of();
        }
        return decorate(groupMessageMapper.selectAfter(afterId, Math.max(1, Math.min(limit, FETCH_LIMIT))));
    }

    /**
     * 当前雏草姬在群里发言。
     * <p>落库后立即触发一次即时回复（由 {@link #triggerReply()} 串行处理，逐条回、每人只回第一条）。</p>
     *
     * @return 刚落库的用户消息（带发送人标签）。
     */
    @Transactional
    public GroupMessage sendUserMessage(String userIdCode, String rawContent) {
        String content = SqlSafety.sanitize(rawContent == null ? "" : rawContent.trim());
        if (content.isEmpty()) {
            throw new IllegalArgumentException("消息不能为空喵~");
        }
        User speaker = resolveUser(userIdCode);
        // 只有登录的雏草姬能在群里发言，游客只可围观
        if (speaker == null) {
            throw new IllegalArgumentException("只有登录的雏草姬才能在群里发言喵~，登录后再来和大家聊吧");
        }
        // 登录雏草姬两次发言间隔 ≥5s，防止刷屏
        Long last = groupMessageMapper.latestUserMessageAt(speaker.getId());
        if (last != null && System.currentTimeMillis() - last < MIN_USER_MESSAGE_INTERVAL_MS) {
            long wait = (MIN_USER_MESSAGE_INTERVAL_MS - (System.currentTimeMillis() - last));
            throw new IllegalArgumentException("发言太快啦，等一会儿再发喵~（约 " + ((wait / 1000) + 1) + " 秒）");
        }
        GroupMessage sent = new GroupMessage("USER", speaker.getId(),
                content, System.currentTimeMillis());
        groupMessageMapper.insert(sent);
        broadcaster.publish(decorateOne(sent));   // SSE 实时推送，前端无需轮询即可收到
        triggerReply();
        return decorateOne(sent);
    }

    /** 触发一次即时回复：把最新的未回用户消息交给串行执行器处理（重复触发安全，无积压时为 no-op）。 */
    public void triggerReply() {
        replyExecutor.execute(this::processPendingImmediately);
    }

    /** 串行执行：只要还有未覆盖的用户消息，就逐条即时回复（每人各回一遍、每人只回第一条）。 */
    private void processPendingImmediately() {
        try {
            while (true) {
                GroupMessage first = claimNextPendingUserMessage();
                if (first == null) {
                    return;
                }
                replyToClaimedMessage(first);
            }
        } catch (Exception e) {
            log.warn("[GroupChatService] 群聊即时回复处理异常（本轮终止，下轮继续）", e);
        }
    }

    /**
     * 原子认领下一条待回复的用户消息：找到未被覆盖且无人生成中的用户消息后，
     * 用 {@code putIfAbsent} 抢占该用户的生成权，避免并发线程重复回同一条。
     */
    private GroupMessage claimNextPendingUserMessage() {
        for (GroupMessage m : groupMessageMapper.selectRecent(FETCH_LIMIT)) {
            if (!"USER".equalsIgnoreCase(m.getSenderType())) {
                continue;
            }
            Long uid = m.getSenderUserId();
            if (uid == null) {
                continue;
            }
            long covered = coveredByUser.getOrDefault(uid, 0L);
            if (m.getId() <= covered) {
                continue;
            }
            if (inFlightByUser.putIfAbsent(uid, Boolean.TRUE) != null) {
                continue;   // 已有线程正在为该用户生成，跳过（同一人串行）
            }
            return m;
        }
        return null;
    }

    /**
     * 针对「这一个用户的这一条（已认领的）消息」生成一条即时回复。
     * <p>规则：以「开始生成那一刻该用户最新的那一条消息」为覆盖边界——生成期间该用户再发的
     * 后续消息不再逐一回，随本次回复一起覆盖（即只回复生成结束前的第一条）。</p>
     *
     * @param first 该用户当前被选中回应的第一条（已认领的）消息
     */
    private void replyToClaimedMessage(GroupMessage first) {
        Long uid = first.getSenderUserId();
        long coverUntil = coverBoundaryFor(uid, first.getId());
        try {
            boolean isSuper = containsSuperMention(first);
            GroupMessage reply = isSuper ? generateSuperReply(first) : generateReply(first);
            if (reply != null) {
                groupMessageMapper.insert(reply);
                broadcaster.publish(decorateOne(reply));   // SSE 实时推送 AI 回复
                log.info("[GroupChatService] {} 回复群里 {} ：{}",
                        isSuper ? "超级小菲" : "taffy", label(first), reply.getContent());
            } else {
                log.info("[GroupChatService] 模型未返回，跳过对 {} 的这条回复（已覆盖）", label(first));
            }
        } catch (Exception e) {
            log.warn("[GroupChatService] 回复 {} 失败：{}", label(first), e.toString());
        } finally {
            // 无论回复成功与否都推进覆盖游标，避免对同一人无限重试/重复回，也避免堵住后续其他用户
            coveredByUser.merge(uid, coverUntil, Math::max);
            inFlightByUser.remove(uid);
        }
    }

    /**
     * 计算「本次回复覆盖到哪一条」：指向生成开始那一刻该用户最新的一条 USER 消息 id。
     * <p>这样生成期间该用户新发的消息（id ≤ 这个边界）都被覆盖，只回第一条。</p>
     */
    private long coverBoundaryFor(Long uid, long currentCoveredMin) {
        long boundary = currentCoveredMin;
        for (GroupMessage m : groupMessageMapper.selectRecent(FETCH_LIMIT)) {
            if (!"USER".equalsIgnoreCase(m.getSenderType())) {
                continue;
            }
            if (!uid.equals(m.getSenderUserId())) {
                continue;
            }
            if (m.getId() > boundary) {
                boundary = m.getId();
            }
        }
        return boundary;
    }

    /** 该群消息是否 @了超级小菲（触发小菲独立回答）。 */
    private boolean containsSuperMention(GroupMessage m) {
        return m.getContent() != null && m.getContent().contains(SUPER_MENTION);
    }

    /**
     * 针对一条雏草姬群消息生成塔菲回应。
     * <p>逐条即时回：只接这一条，用「@N 号雏草姬」明确称呼发送人，直接对着内容接话。</p>
     */
    private GroupMessage generateReply(GroupMessage msg) {
        StringBuilder sb = new StringBuilder();
        sb.append("===== 本轮任务 =====\n")
          .append("雏草姬给 taffy 单独发了这条群消息，请立即接住 ta：\n")
          .append("① 说话开头先以「@").append(mentionOf(msg)).append("」点名 ta，点名后紧接着正常说话；\n")
          .append("② 只回应这一条，内容直接对着 ta 发的这句接话，不要客套寒暄、不要开场白、不要结尾客套；\n")
          .append("③ 短句为主，带一点点塔菲的自恋、拿捏和节目效果;\n")
          .append("④ 只输出你发到群里的那一条消息本身，不要解释、不要前缀；点名的「@N 号雏草姬」要保留在开头。\n\n")
          .append("===== 这位雏草姬发的消息 =====\n")
          .append(label(msg)).append("：").append(msg.getContent()).append("\n")
          .append("\n===== 群里的近期消息（供你参考语气与已说过的话）=====\n")
          .append(buildGroupContext());
        String system = promptService.buildSystem(null, "塔菲在雏草姬群里即时回复一条群消息", buildGroupContext());
        String text = callModel(system, sb.toString());
        if (text == null || text.isBlank()) {
            return null;
        }
        return new GroupMessage("TAFFY", null, ensureMention(text.strip(), mentionOf(msg)), System.currentTimeMillis());
    }

    /** 针对一条 {@code @超级小菲} 的群消息，生成「超级小菲」的回答（taffy 让路不回该条）。 */
    private GroupMessage generateSuperReply(GroupMessage msg) {
        String content = msg.getContent().replace(SUPER_MENTION, "").trim();
        StringBuilder q = new StringBuilder();
        q.append("===== 本轮任务 =====\n")
         .append("雏草姬在群里 @了你（超级小菲），请立即认真回答 ta 这一条：\n")
         .append("① 说话开头先以「@").append(mentionOf(msg)).append("」点名 ta；\n")
         .append("② 用你人设的语气，直接回答这条问题：可以先说结论，再展开讲清楚，给得出解释/步骤/建议就完整给出；\n")
         .append("③ 不客套寒暄：不开场问候，直接进入回答；结尾也别堆客套话，可以有一句轻轻关心；\n")
         .append("④ 只输出你发到群里的那一条消息本身，不要解释、不要前缀；不要再把『@超级小菲』打一遍。\n\n")
         .append("===== 这位雏草姬 @你 的问话 =====\n")
         .append(label(msg)).append("：").append(content).append("\n");
        String system = superXiaofeiPromptService.buildSystem(null);
        String text = callModel(system, q.toString());
        if (text == null || text.isBlank()) {
            return null;
        }
        GroupMessage reply = new GroupMessage("SUPER_XIAOFEI", null, text.strip(), System.currentTimeMillis());
        reply.setContent(ensureMention(reply.getContent(), mentionOf(msg)));
        return reply;
    }

    /** 组装群聊历史上下文（发送人标签 + 内容，供 AI 了解群里都在聊什么）。 */
    private String buildGroupContext() {
        List<GroupMessage> recent = groupMessageMapper.selectRecent(40);
        StringBuilder sb = new StringBuilder("（雏草姬群近况，供参考语气与已说过的话）\n");
        for (GroupMessage m : recent) {
            sb.append(label(m)).append("：").append(m.getContent()).append("\n");
        }
        return sb.toString();
    }

    private List<GroupMessage> decorate(List<GroupMessage> list) {
        List<GroupMessage> out = new ArrayList<>(list.size());
        for (GroupMessage m : list) {
            out.add(decorateOne(m));
        }
        return out;
    }

    private GroupMessage decorateOne(GroupMessage m) {
        m.setSenderLabel(label(m));
        return m;
    }

    /** 发送方展示/提示标签。 */
    private String label(GroupMessage m) {
        if ("TAFFY".equalsIgnoreCase(m.getSenderType())) {
            return "taffy";
        }
        if ("SUPER_XIAOFEI".equalsIgnoreCase(m.getSenderType())) {
            return "超级小菲";
        }
        if (m.getSenderUserId() == null) {
            return "神秘雏草姬";
        }
        return mentionOf(m);
    }

    /** 「N 号雏草姬」（N 为识别码），用于群里点名称呼。 */
    private String mentionOf(GroupMessage m) {
        if (m.getSenderUserId() == null) {
            return "雏草姬";
        }
        return userService.findById(m.getSenderUserId())
                .map(u -> u.getCode() + " 号雏草姬")
                .orElse("雏草姬");
    }

    /** 确保回复开头确实带上了「@N 号雏草姬」点名（模型万一省略时补上）。 */
    private String ensureMention(String text, String mention) {
        if (text == null) {
            return text;
        }
        String at = "@" + mention;
        if (text.startsWith(at) || text.startsWith(at + "，") || text.startsWith(at + ",")
                || text.startsWith(at + " ") || text.startsWith("@")) {
            return text;
        }
        return at + " " + text;
    }

    private User resolveUser(String userIdCode) {
        if (userIdCode == null || userIdCode.isBlank()) {
            return null;
        }
        return userService.findByCode(userIdCode.trim()).orElse(null);
    }

    private String callModel(String system, String user) {
        try {
            return bareClient.prompt().system(system).user(user).call().content();
        } catch (Exception e) {
            log.warn("[GroupChatService] 大模型调用失败：{}", e.toString());
            return null;
        }
    }
}
