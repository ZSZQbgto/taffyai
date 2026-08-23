package com.tfyai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 小菲（taffy 的低龄化版，8 岁）人设提供者。
 * <p>内容外置在 {@code classpath:persona/xiaofei.txt}，资源位置可由配置项
 * {@code app.persona.xiaofei} 覆盖（支持 {@code file:} 外部路径）。启动时读取一次并缓存。
 */
@Component
public class XiaofeiProvider {

    /** 默认资源路径（相对 classpath）。 */
    public static final String RESOURCE = "persona/xiaofei.txt";

    private final String location;
    private final String persona;

    public XiaofeiProvider(@Value("${app.persona.xiaofei:classpath:" + RESOURCE + "}") String location) {
        this.location = location;
        this.persona = load();
    }

    private String load() {
        try {
            Resource res = new DefaultResourceLoader().getResource(location);
            if (!res.exists()) {
                throw new IllegalStateException("未找到 小菲 人设资源：" + location);
            }
            byte[] bytes = StreamUtils.copyToByteArray(res.getInputStream());
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取 小菲 人设资源失败: " + location, e);
        }
    }

    /** 返回小菲人设文本。 */
    public String getPersona() {
        return persona;
    }
}
