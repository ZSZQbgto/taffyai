package com.tfyai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 超级小菲（小菲进化版：更聪明、更专业、回复更完整）人设提供者。
 * <p>内容外置在 {@code classpath:persona/super_xiaofei.txt}，资源位置可由配置项
 * {@code app.persona.super-xiaofei} 覆盖（支持 {@code file:} 外部路径）。启动时读取一次并缓存。</p>
 */
@Component
public class SuperXiaofeiProvider {

    /** 默认资源路径（相对 classpath）。 */
    public static final String RESOURCE = "persona/super_xiaofei.txt";

    private final String location;
    private final String persona;

    public SuperXiaofeiProvider(@Value("${app.persona.super-xiaofei:classpath:" + RESOURCE + "}") String location) {
        this.location = location;
        this.persona = load();
    }

    private String load() {
        try {
            Resource res = new DefaultResourceLoader().getResource(location);
            if (!res.exists()) {
                throw new IllegalStateException("未找到 超级小菲 人设资源：" + location);
            }
            byte[] bytes = StreamUtils.copyToByteArray(res.getInputStream());
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取 超级小菲 人设资源失败: " + location, e);
        }
    }

    /** 返回超级小菲人设文本。 */
    public String getPersona() {
        return persona;
    }
}
