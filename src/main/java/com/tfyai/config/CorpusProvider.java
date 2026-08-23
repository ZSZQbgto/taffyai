package com.tfyai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * taffy 语料库提供者。
 * <p>读取 {@code classpath:persona/corpus.txt}（每行一条语料），资源位置可由配置项
 * {@code app.persona.corpus} 覆盖（支持 {@code file:} 外部路径），供两处使用：
 * <ul>
 *   <li><b>向量引导</b>：构建进程内向量索引，对话时按相关度召回语料片段注入提示词；</li>
 *   <li><b>小菲弹幕</b>：作为随机弹幕语料池。</li>
 * </ul>
 * 启动时读取一次并缓存。
 */
@Component
public class CorpusProvider {

    /** 默认资源路径（相对 classpath）。 */
    public static final String RESOURCE = "persona/corpus.txt";

    private final String location;
    private final List<String> corpus;

    public CorpusProvider(@Value("${app.persona.corpus:classpath:" + RESOURCE + "}") String location) {
        this.location = location;
        this.corpus = load();
    }

    private List<String> load() {
        try {
            Resource res = new DefaultResourceLoader().getResource(location);
            if (!res.exists()) {
                throw new IllegalStateException("未找到 taffy 语料资源：" + location);
            }
            byte[] bytes = StreamUtils.copyToByteArray(res.getInputStream());
            String text = new String(bytes, StandardCharsets.UTF_8);
            List<String> lines = new ArrayList<>();
            for (String line : text.split("\r?\n")) {
                String s = line.trim();
                if (!s.isEmpty()) {
                    lines.add(s);
                }
            }
            if (lines.isEmpty()) {
                throw new IllegalStateException("taffy 语料内容为空：" + location);
            }
            return List.copyOf(lines);
        } catch (IOException e) {
            throw new IllegalStateException("读取 taffy 语料失败: " + location, e);
        }
    }

    /** 返回全部语料（只读）。 */
    public List<String> getAll() {
        return corpus;
    }
}
