package com.tfyai.service;

import com.tfyai.domain.ChatMessage;
import com.tfyai.domain.Conversation;
import com.tfyai.domain.User;
import com.tfyai.mapper.ChatMessageMapper;
import com.tfyai.mapper.ConversationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 对话会话业务：会话 CRUD + 消息存取（供历史展示）。
 * <p>AI 上下文记忆由 {@code MysqlChatMemoryRepository} 维护，二者共用 {@code chat_message} 表。
 * <p>会话按用户归属：以识别码（{@code userIdCode}）定位用户，会话 {@code user_id} 标记归属；
 * 列表/读取/改名/删除只作用于当前用户（或游客）自己名下的会话，不同用户互不可见。</p>
 */
@Service
public class ConversationService {

    private final ConversationMapper conversationMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final UserService userService;
    private final DynamicCorpusService dynamicCorpusService;
    private final CorpusVectorService corpusVectorService;

    public ConversationService(ConversationMapper conversationMapper, ChatMessageMapper chatMessageMapper,
                               UserService userService, DynamicCorpusService dynamicCorpusService,
                               CorpusVectorService corpusVectorService) {
        this.conversationMapper = conversationMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.userService = userService;
        this.dynamicCorpusService = dynamicCorpusService;
        this.corpusVectorService = corpusVectorService;
    }

    /** 新建会话（记入指定识别码用户名下；识别码空/无效视为游客），返回带自增 id 的对象。 */
    @Transactional
    public Conversation create(String userIdCode) {
        return create(userIdCode, null);
    }

    /** 新建会话，可指定人设模式。{@code mode} 为 'super' 表示超级小菲，其余按 taffy。 */
    @Transactional
    public Conversation create(String userIdCode, String mode) {
        long now = System.currentTimeMillis();
        boolean superMode = "super".equalsIgnoreCase(mode);
        Conversation c = new Conversation();
        c.setTitle(superMode ? "超级小菲" : "新对话");
        c.setMode(superMode ? "super" : "taffy");
        c.setUserId(resolveUserId(userIdCode));
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        conversationMapper.insert(c);
        return c;
    }

    /** 会话列表（仅当前用户名下，按最近更新倒序；游客返回游客会话）。 */
    public List<Conversation> list(String userIdCode) {
        return conversationMapper.selectListByUser(resolveUserId(userIdCode));
    }

    /** 按主键查询。调用方需用 {@link #isOwner} 校验归属。 */
    public Optional<Conversation> get(Long id) {
        return Optional.ofNullable(conversationMapper.selectById(id));
    }

    /** 判断某会话是否属于给定识别码用户（或游客）名下。 */
    public boolean isOwner(Long id, String userIdCode) {
        Optional<Conversation> opt = get(id);
        if (opt.isEmpty()) {
            return false;
        }
        Long owner = opt.get().getUserId();
        Long self = resolveUserId(userIdCode);
        return java.util.Objects.equals(owner, self);
    }

    /** 某会话的消息（按时间升序），仅返回 USER/ASSISTANT 供前端渲染。 */
    public List<ChatMessage> messages(Long conversationId) {
        return chatMessageMapper.findByConversationId(conversationId);
    }

    /**
     * 跨用户联动：汇总目标雏草姬（按识别码定位）名下会话的近期对话，生成一段摘要文本，
     * 供 taffy 在被问起「某某号雏草姬跟你说了什么」时参考。属于联动功能，不做归属校验。
     *
     * @param targetCode 目标识别码（如 18/26）
     * @param userLimit  最多取该用户名下几个会话
     * @param msgLimit   每个会话最多取最近几条消息（USER/ASSISTANT 混合）
     * @return 结构化摘要文本；目标不存在或无内容时返回 null
     */
    public String crossUserDigest(String targetCode, int userLimit, int msgLimit) {
        Optional<User> opt = userService.findByCode(targetCode);
        if (opt.isEmpty()) {
            return null;
        }
        User target = opt.get();
        List<Conversation> convos = conversationMapper.selectListByUser(target.getId());
        if (convos.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("（另一名雏草姬的近期对话摘要）识别码 ").append(target.getCode()).append(" 号雏草姬");
        if (notBlankSafe(target.getNickname())) {
            sb.append("（昵称 ").append(target.getNickname()).append("）");
        }
        sb.append(" 的名下会话：");
        int taken = 0;
        for (Conversation c : convos) {
            if (taken >= userLimit) {
                break;
            }
            List<ChatMessage> msgs = chatMessageMapper.findByConversationId(c.getId());
            List<ChatMessage> usable = msgs.stream()
                    .filter(m -> "USER".equalsIgnoreCase(m.getMessageType())
                            || "ASSISTANT".equalsIgnoreCase(m.getMessageType()))
                    .toList();
            if (usable.isEmpty()) {
                continue;
            }
            int from = Math.max(0, usable.size() - msgLimit);
            sb.append("\n[会话「").append(c.getTitle() == null ? "新对话" : c.getTitle()).append("」]");
            for (int i = from; i < usable.size(); i++) {
                ChatMessage m = usable.get(i);
                String who = "USER".equalsIgnoreCase(m.getMessageType()) ? "雏草姬" : "taffy";
                sb.append("\n").append(who).append("：").append(m.getContent());
            }
            taken++;
        }
        return sb.toString();
    }

    private static boolean notBlankSafe(String s) {
        return s != null && !s.isBlank();
    }

    /** 更新会话标题与更新时间（需先通过归属校验）。 */
    @Transactional
    public boolean updateTitle(Long id, String title) {
        String trimmed = com.tfyai.util.SqlSafety.sanitize(title == null ? "" : title.trim());
        if (trimmed.isEmpty() || conversationMapper.selectById(id) == null) {
            return false;
        }
        String safe = trimmed.length() > 128 ? trimmed.substring(0, 128) : trimmed;
        conversationMapper.updateTitle(id, safe, System.currentTimeMillis());
        return true;
    }

    /**
     * 跨用户「传话」投递：把一条 taffy 转述给目标雏草姬的消息写入其名下最近活跃的会话
     * （作为 ASSISTANT 消息持久化，目标回来后可见）。目标不存在返回 null。
     *
     * @param toCode 目标雏草姬识别码
     * @param relayedText 要写入的转述文本（已含原话 + taffy 评价）
     * @return 写入的目标会话 id，投递失败返回 null
     */
    @Transactional
    public Long deliverRelay(String toCode, String relayedText) {
        if (relayedText == null || relayedText.isBlank()) {
            return null;
        }
        Optional<User> target = userService.findByCode(toCode);
        if (target.isEmpty()) {
            return null;
        }
        List<Conversation> convos = conversationMapper.selectListByUser(target.get().getId());
        Long convId;
        if (convos.isEmpty()) {
            // 目标还没有会话：先建一个
            Conversation c = create(toCode);
            convId = c.getId();
        } else {
            // 取最近更新的会话
            convId = convos.get(0).getId();
        }
        chatMessageMapper.insert(new ChatMessage(convId, "ASSISTANT", relayedText, System.currentTimeMillis()));
        conversationMapper.touch(convId, System.currentTimeMillis());
        return convId;
    }

    /** 删除会话（连同其消息，并从语料库同步移除对应内容）。 */
    @Transactional
    public void delete(Long id) {
        chatMessageMapper.deleteByConversationId(id);
        conversationMapper.delete(id);
        boolean removed = dynamicCorpusService.removeConversation(id);
        if (removed) {
            corpusVectorService.reindexInPlace();
        }
    }

    /** 识别码 → 用户物理 id；识别码空/无效返回 null（游客）。 */
    private Long resolveUserId(String userIdCode) {
        if (userIdCode == null || userIdCode.isBlank()) {
            return null;
        }
        Optional<User> opt = userService.findByCode(userIdCode.trim());
        return opt.map(User::getId).orElse(null);
    }
}
