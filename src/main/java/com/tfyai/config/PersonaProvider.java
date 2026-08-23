package com.tfyai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * taffy 人格（system prompt）配置。
 * <p>内容外置到 {@code classpath:persona/taffy.txt}，便于单独维护，
 * 不再硬编码在 Controller 中。资源位置可由配置项 {@code app.persona.taffy} 覆盖
 * （支持 {@code file:} 外部路径，无需重新打包即可换人格）。本 Bean 在启动时读取一次并缓存。
 */
@Component
public class PersonaProvider {

    /** 默认资源路径（相对 classpath）。 */
    public static final String RESOURCE = "persona/taffy.txt";

    private final String location;
    private final String persona;

    public PersonaProvider(@Value("${app.persona.taffy:classpath:" + RESOURCE + "}") String location) {
        this.location = location;
        this.persona = load();
    }

    private String load() {
        try {
            Resource res = new DefaultResourceLoader().getResource(location);
            if (!res.exists()) {
                throw new IllegalStateException("未找到 taffy 人格资源：" + location);
            }
            byte[] bytes = StreamUtils.copyToByteArray(res.getInputStream());
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取 taffy 人格资源失败: " + location, e);
        }
    }

    /** 返回人格文本。 */
    public String getPersona() {
        return persona;
    }
}
