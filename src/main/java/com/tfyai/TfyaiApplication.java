package com.tfyai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Spring AI 项目主入口。
 * <p>
 * 当前框架包含：
 * <ul>
 *   <li>Spring AI Alibaba DashScope（通义千问：AI 对话 + 小菲副AI）</li>
 *   <li>进程内语料向量引导（TF-IDF 字符 n-gram，无需 Milvus/外部向量库）</li>
 *   <li>MyBatis + MySQL + Druid 连接池（用户档案 / 会话 / 消息持久化）</li>
 *   <li>群聊（雏草姬群 + taffy 随机 3~5 分钟主动冒泡）、敏感词过滤、对话记忆、BCrypt 密码加密等</li>
 * </ul>
 */
@SpringBootApplication
@EnableScheduling
public class TfyaiApplication {

    public static void main(String[] args) {
        SpringApplication.run(TfyaiApplication.class, args);
    }
}
