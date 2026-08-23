package com.tfyai.service;

import com.tfyai.domain.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 动态对话语料池：把运行中所有雏草姬的对话内容收集为 taffy 的补充语料，供其自由调用；
 * 但入库前一律<b>脱敏</b>——替换识别码（N 号雏草姬）、昵称、真实姓名、手机号、邮箱等个人信息，
 * 保证被召回的片段永远不会暴露「谁说了什么」或用户身份。
 *
 * <p>按会话（conversationId）分组存储，删除会话时同步移除对应语料并通知上层重建索引。</p>
 */
@Service
public class DynamicCorpusService {

    private static final Logger log = LoggerFactory.getLogger(DynamicCorpusService.class);

    /** conversationId → 该会话脱敏后的语料行。 */
    private final Map<Long, List<String>> corpusByConv = new ConcurrentHashMap<>();

    /** 身份替换占位符。 */
    private static final String CODE_PLACEHOLDER = "〈一位雏草姬〉";
    private static final String NICK_PLACEHOLDER = "〈昵称〉";
    private static final String NAME_PLACEHOLDER = "〈姓名〉";

    private final UserService userService;

    public DynamicCorpusService(UserService userService) {
        this.userService = userService;
    }

    /**
     * 加入一条对话消息到语料池（先脱敏）。通常由记忆持久化环节调用。
     *
     * @param conversationId 所属会话 id
     * @param content        消息原文
     */
    public void addMessage(Long conversationId, String content) {
        if (conversationId == null || content == null) {
            return;
        }
        String safe = anonymize(content);
        String clean = safe.trim();
        if (clean.isBlank()) {
            return;
        }
        corpusByConv.computeIfAbsent(conversationId, k -> new ArrayList<>()).add(clean);
    }

    /**
     * 移除某会话的全部语料（删除对话时调用，实现删除联动）。
     *
     * @return 是否确实清理了一些内容
     */
    public boolean removeConversation(Long conversationId) {
        return conversationId != null && corpusByConv.remove(conversationId) != null;
    }

    /** 清空所有动态语料。 */
    public void clearAll() {
        corpusByConv.clear();
    }

    /** 动态语料总数（已脱敏）。 */
    public int size() {
        int n = 0;
        for (List<String> v : corpusByConv.values()) {
            n += v.size();
        }
        return n;
    }

    /** 返回全部脱敏动态语料的只读快照（供合并建索引使用）。 */
    public List<String> snapshot() {
        List<String> all = new ArrayList<>();
        for (List<String> v : corpusByConv.values()) {
            all.addAll(v);
        }
        return List.copyOf(all);
    }

    /**
     * 脱敏：把所有用户的可识别身份信息替换成占位符，防止语料泄露个人信息。
     * 覆盖：识别码（如 18号雏草姬 / 26 号）、昵称、真实姓名、手机号、邮箱、电话。
     */
    public String anonymize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = text;
        List<User> users;
        try {
            users = userService.list();
        } catch (Exception e) {
            users = List.of();
        }
        for (User u : users) {
            if (u == null) {
                continue;
            }
            // 识别码：如「18号雏草姬」「18 号雏草姬」「26号」——先换编号类
            if (u.getCode() != null && !u.getCode().isBlank()) {
                String code = u.getCode().trim();
                // N 号雏草姬 / N号雏草姬
                s = s.replaceAll("(?<!\\d)" + Pattern.quote(code) + "\\s*号\\s*雏草姬", CODE_PLACEHOLDER);
                s = s.replaceAll("(?<!\\d)" + Pattern.quote(code) + "\\s*号", CODE_PLACEHOLDER);
            }
            // 昵称
            if (u.getNickname() != null && !u.getNickname().isBlank()) {
                s = replaceWholeWord(s, u.getNickname(), NICK_PLACEHOLDER);
            }
            // 真实姓名
            if (u.getRealName() != null && !u.getRealName().isBlank()) {
                s = replaceWholeWord(s, u.getRealName(), NAME_PLACEHOLDER);
            }
            // 手机号
            if (u.getPhone() != null && !u.getPhone().isBlank()) {
                s = replaceWholeWord(s, u.getPhone(), NICK_PLACEHOLDER);
            }
            // 邮箱
            if (u.getEmail() != null && !u.getEmail().isBlank()) {
                s = replaceWholeWord(s, u.getEmail(), NICK_PLACEHOLDER);
            }
        }
        // 泛化兜底：裸的「X号」（非雏草姬字样）也归为占位，避免残留编号
        s = replaceBareCode(s);
        return s;
    }

    /** 替换（宽松）：只要能匹配到身份词就替换，宁可多替换也不泄露身份。 */
    private String replaceWholeWord(String s, String target, String placeholder) {
        if (target == null || target.isBlank()) {
            return s;
        }
        String t = target.trim();
        if (t.length() <= 1) {
            // 单字符过于常见，只做整词匹配，避免把语料打满占位
            return s.replaceAll("(?<![\\w\\u4e00-\\u9fff])" + Pattern.quote(t) + "(?![\\w\\u4e00-\\u9fff])", placeholder);
        }
        // 2 字及以上：宽松替换所有出现（隐私优先）
        return s.replace(t, placeholder);
    }

    /** 兜底：把脱敏后仍残留的裸编号「12号」「3号」替换为占位。 */
    private String replaceBareCode(String s) {
        return s.replaceAll("(?<![A-Za-z0-9])\\p{Digit}{1,3}\\s*号(?![\\w\\u4e00-\\u9fff])", CODE_PLACEHOLDER);
    }
}
