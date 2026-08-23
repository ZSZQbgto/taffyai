# Security Notes

## 依赖安全

本项目当前使用进程内纯 Java 语料向量检索（`CorpusVectorIndex`），**不引入** Milvus / gRPC / Protocol Buffers / Spring AI 向量库等选配依赖，因此早期由 Milvus 传递依赖带来的已知漏洞（CVE-2025-55163、CVE-2024-7254、CVE-2025-48924、CVE-2026-22738 等）已随 `pom.xml` 移除相关依赖而消除。

> 说明：如未来重新接入外部向量库/向量数据库，建议先核对目标依赖及其传递依赖的最新 CVE，再决定是否引入。

## 其他安全要点

- 用户密码仅以 **BCrypt** 哈希存储（`spring-security-crypto`），接口响应不会返回密码哈希。
- 前端采用 **Markdown → HTML** 渲染并做 XSS 转义（`esc`/`escHtml`），用户输入被转义后再插入 DOM。
- 主对话为出站 HTTP 调用 DashScope（通义千问），不在本地监听额外端口。
