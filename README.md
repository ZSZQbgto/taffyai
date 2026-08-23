# tfyai

**中文** | [English](#english)

基于 **Spring AI Alibaba（DashScope / 通义千问）** 的 taffy 人设 AI 对话 + 用户注册 + 语料向量引导 + 小菲弹幕示例项目，支持**前后端中英双语切换**。

- 后端：Spring Boot 3.5 + Spring AI 1.0 + MyBatis + MySQL + Druid
- 前端：原生 HTML/CSS/JS 静态页（无构建，托管于 `src/main/resources/static`）
- 人设：永雏塔菲（taffy），人格外置在 `persona/taffy.txt`；副 AI「小菲」（8 岁）在 `persona/xiaofei.txt`
- 语料向量引导：双引擎检索 —— DashScope Embedding 语义向量（主路径）+ 纯 Java 进程内 TF-IDF（`CorpusVectorIndex`，自动降级），**无需 Milvus / 外部向量库**

> 特性速览：
> 1. **用户注册/登录**：昵称、姓名、性别、生日、手机号、邮箱、城市、职业、星座、血型、爱好、座右铭、自我介绍等 ≥10 项个人信息；唯一识别码由系统按「从 0 起的序号」自动分配（0 号雏草姬、1 号雏草姬…，含 Luhn 校验位）+ 密码（BCrypt 加密）；MyBatis 持久化到 `user` 表。
> 2. **语料向量引导**：taffy 语料（`persona/corpus.txt`）在进程内建向量索引，对话时按问题召回相关语料片段注入提示词。
> 3. **副 AI「小菲」**：taffy 的低龄化（8 岁）版本，随机读取主对话文段，在整个页面上层以 bilibili 弹幕式滚动评论。
> 4. **针对性调教**：按识别码分类管理，聊天时按档案个性化——如「0 号雏草姬」动态注入身份/爱好/生日等。
> 5. **雏草姬群聊**：所有雏草姬共用一个群 + taffy 贯通全局。群里发言不喊昵称（一律「N 号雏草姬」）；taffy 只看大家发的消息回复「上面的消息」，随机 10~20 秒回一次、不逐条回、不客套寒暄直接接内容；群内长期无人说话时随机 3~5 分钟主动冒个泡。群里 **@超级小菲** 时由「超级小菲」（聪明版 8 岁）来回答该条问题，taffy 让路不回该条。
> 6. **中英双语切换**：主页与登录页右上角均有语言按钮（EN / 中），一键切换界面语言；偏好保存在浏览器 `localStorage`，首次访问按浏览器语言自动探测；前端所有 `fetch` 自动附带 `Accept-Language`，后端据此返回对应语言的提示文案，AI 在英文界面下以英文作答。

---

## 技术栈

| 层 | 技术 |
| --- | --- |
| Web | Spring Boot 3.5（Java 17） |
| AI | Spring AI Alibaba DashScope（qwen-plus）+ ChatClient |
| 对话记忆 | Spring AI `MessageWindowChatMemory`（进程内内存） |
| ORM | MyBatis（`mybatis-spring-boot-starter` 3.0.3） |
| 数据库 | MySQL + Druid 连接池 |
| 前端 | 原生 HTML / CSS / JS + SSE 流式（无框架） |
| 国际化 | 前端 `js/i18n.js` 字典 + `data-i18n` 属性；后端 `util/Messages.java` 按 `Accept-Language` 选文案 |

> 注：pom 已引入 Milvus 向量存储依赖，但默认 `exclude` 掉该自动配置，无 Milvus 环境也可独立启动。

---

## 快速开始

### 1. 初始化数据库

MySQL 用户 `root`，密码 `123456`（可改 `application.properties`）：

```bash
mysql -uroot -p123456 < src/main/resources/db/schema.sql
```

脚本会创建库 `tfyai` 及其全部表（`user` / `conversation` / `chat_message` / `group_message`）。

### 2. 配置 DashScope API Key（推荐环境变量）

敏感配置全部支持环境变量注入，不改代码、不进版本库：

| 环境变量 | 说明 | 默认 |
| --- | --- | --- |
| `DASHSCOPE_API_KEY` | DashScope API Key（对话 + Embedding） | 空（Embedding 自动降级 TF-IDF） |
| `APP_JWT_SECRET` | JWT 签名密钥（生产必改，≥32 字符） | 开发占位值 |
| `APP_PERSONA_TAFFY` / `APP_PERSONA_XIAOFEI` / `APP_PERSONA_SUPER_XIAOFEI` / `APP_PERSONA_CORPUS` | 人格/语料文件路径，支持 `classpath:` 与 `file:` 前缀 | classpath 内置文件 |
| `APP_VECTOR_EMBEDDING` | 是否启用 Embedding 语义检索 | `true` |
| `APP_GROUP_REPLY_POOL_SIZE` / `APP_GROUP_REPLY_QUEUE_CAPACITY` | 群聊回复线程池大小 / 队列容量 | `2` / `64` |

PowerShell 示例：

```powershell
$env:DASHSCOPE_API_KEY = "sk-your-key"
```

也可直接在 `application.properties` 里填写（仅本地调试）。

### 3. 启动

```bash
mvn spring-boot:run
# 或
java -jar target/tfyai-0.0.1-SNAPSHOT.jar
```

启动后访问骨架页面：<http://localhost:8080>

---

## 项目结构

```
src/main/java/com/tfyai
├── TfyaiApplication.java             # 主入口
├── config
│   ├── PersonaProvider.java          # 读取 taffy 人格（persona/taffy.txt）
│   ├── XiaofeiProvider.java          # 读取 小菲（8 岁）人格（persona/xiaofei.txt）
│   ├── SuperXiaofeiProvider.java     # 读取 超级小菲人格（persona/super_xiaofei.txt）
│   ├── CorpusProvider.java           # 读取语料库（persona/corpus.txt）
│   └── GroupChatScheduler.java       # 群聊定时器（taffy 随机 10~20 秒回复上面的消息）
├── controller
│   ├── ChatController.java           # taffy 主对话（向量引导 + 用户针对性调教 + 流式）
│   ├── XiaofeiController.java        # 小菲弹幕副AI（/ai/xiaofei/danmaku）
│   ├── RelayController.java          # 传话（/ai/relay|intent）
│   ├── ProactiveController.java      # 主动发言（/ai/proactive）
│   ├── UserController.java           # 用户注册/登录/档案（/api/users）
│   ├── VectorController.java         # 语料向量引导（/api/vector/reindex|retrieve）
│   ├── ConversationController.java   # 会话管理
│   └── GroupChatController.java      # 雏草姬群聊（/api/group/*）
├── service
│   ├── UserService.java              # 用户业务（识别码、BCrypt）
│   ├── TaffyPromptService.java       # 组装 system（人格 + 用户调教 + 向量语料）
│   ├── SuperXiaofeiPromptService.java# 组装 超级小菲 的 system 提示词
│   ├── CorpusVectorService.java      # 语料向量引导服务（Embedding + TF-IDF 双引擎）
│   ├── CorpusVectorIndex.java        # 进程内 TF-IDF 字符 n-gram 向量检索（降级路径）
│   ├── CorpusEmbeddingIndex.java     # Embedding 语义向量索引（不可变快照，余弦检索）
│   ├── GroupEventBroadcaster.java    # 群聊 SSE 实时广播器（订阅/推送/回放/心跳）
│   ├── LoginRateLimiter.java         # 登录失败限流（阈值锁定）
│   ├── DynamicCorpusService.java     # 动态语料（会话消息进语料池，支持匿名/清理）
│   ├── GroupChatService.java         # 群聊业务（发送/历史/回复上面的消息）
│   └── ConversationService.java      # 会话业务
├── mapper
│   ├── UserMapper.java               # 用户 Mapper
│   ├── ConversationMapper.java
│   ├── ChatMessageMapper.java
│   └── GroupMessageMapper.java       # 群消息 Mapper
├── memory
│   └── MysqlChatMemoryRepository.java# 对话记忆（MySQL 持久化）
├── util
│   ├── UserIdCodec.java              # 识别码（登记序号从 0 起 + Luhn 校验位）编解码
│   ├── SqlSafety.java                # SQL 注入特征检测与净化
│   └── Messages.java                 # 中英双语工具（按 Accept-Language 选文案 / 英文回复指令）
└── domain
    ├── User.java / Conversation.java / ChatMessage.java
    ├── GroupMessage.java             # 群聊消息实体（USER/TAFFY/SUPER_XIAOFEI）
    └── dto/                          # 请求 DTO（UserRegisterRequest / UserLoginRequest / UserUpdateProfileRequest）

src/main/resources
├── application.properties            # 端口 / DashScope / 数据源 / MyBatis
├── banner.txt
├── persona/
│   ├── taffy.txt                     # taffy 人格（system prompt，外置配置）
│   ├── xiaofei.txt                   # 小菲（8 岁）人格
│   ├── super_xiaofei.txt             # 超级小菲人格
│   └── corpus.txt                    # 语料库（向量引导 + 弹幕语料池）
├── db/schema.sql                     # 建库建表脚本（user / conversation / chat_message / group_message）
├── mapper/*.xml                      # MyBatis SQL
└── static/                           # 前端静态页（Spring Boot 直接托管）
    ├── index.html                    # 聊天主页（骨架，含弹幕层）
    ├── login.html                    # 独立登录 / 注册页
    ├── taffy.gif / taffy2.gif        # taffy 动图素材
    ├── css/
    │   ├── style.css                 # 主页样式
    │   └── login.css                 # 登录 / 注册页样式
    └── js/
        ├── app.js                    # 主页逻辑（流式对话 / 会话 / 用户 / 弹幕 / 传话）
        ├── login.js                  # 登录 / 注册页逻辑
        ├── theme.js                  # 深浅主题切换
        └── i18n.js                   # 中英双语切换（字典 + data-i18n + Accept-Language 拦截）
```

---

## API 一览

### AI 对话（taffy）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET/POST | `/ai/chat?q=你好&userId=18` | 单次对话，`userId` 为识别码（针对性调教），返回 JSON `{question, answer}` |
| GET/POST | `/ai/chat/stream?q=你好&userId=18` | 流式对话（SSE，`text/event-stream`） |
| POST | `/ai/memory/clear` | 清空对话记忆 |
| POST | `/ai/proactive?conversationId=1&userId=18` | 塔菲按上文主动挑起一条消息（仅在线用户，结果作为 ASSISTANT 消息持久化） |

### 雏草姬群聊（所有人共用一个群，taffy 贯通全局）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/group/history?limit=50` | 拉取最近群消息（升序，含发送人标签，不带昵称） |
| GET | `/api/group/events?afterId=0` | **SSE 实时推送**新群消息（断线自动重连，前端监听主路径） |
| GET | `/api/group/poll?afterId=123&limit=100` | 增量拉取新消息（SSE 不可用时的 2s 降级轮询） |
| POST | `/api/group/send?userId=18&content=...` | 当前雏草姬发言（userId 为识别码；落库后立即触发即时回复） |
| POST | `/api/group/proactive` | 立即触发一次「回复上面的消息」（调试用；无可回内容返回 noop） |

> 群聊行为：发言不喊昵称（一律「N 号雏草姬」）；雏草姬发一条后塔菲**立即逐条即时回复**（同一人只回其第一条，生成期间的后续消息随本次覆盖），回复由有界队列线程池执行（`app.group.reply.*` 可配），`GroupChatScheduler` 每 2 秒兜底泵补漏。新消息经 `/api/group/events` SSE 实时推送。群消息里 **@超级小菲** 时由「超级小菲」回答该条问题（`sender_type=SUPER_XIAOFEI`），taffy 让路不回该条。

### 用户（注册 / 登录 / 档案 / 在线状态）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/users/register` | 注册 ≥10 项个人信息，分配唯一识别码 + BCrypt 密码；返回 `{code, user}` |
| POST | `/api/users/login` | 登录 `{code, password}`；登录即标记在线 |
| GET | `/api/users/{code}` | 按识别码查档案（含 `isOnline`/`lastActiveAt`） |
| PUT | `/api/users/{code}` | 更新个人信息 |
| POST | `/api/users/{code}/online` | 标记在线（登录 / 心跳 / 页面恢复） |
| POST | `/api/users/{code}/offline` | 标记离线（退出登录） |

### 语料向量引导（进程内）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/vector/reindex` | 重建语料向量索引，返回 `{indexed, enabled, engine}` |
| POST | `/api/vector/retrieve` | 按 `{query, topK}` 召回相关语料，返回 `{hits, enabled, engine}`（`engine`：`embedding`/`tfidf`） |

### 小菲（副 AI 弹幕）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/ai/xiaofei/danmaku` | body `{text: 主对话文段}` → 返回一句 8 岁小菲的短弹幕评论 `{comment}` |

### 会话（MySQL 持久化）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET/POST/PUT/DELETE | `/api/conversations...` | 会话管理（列表/新建/消息/标题/删除） |

---

## 语料向量引导说明（双引擎）

- **主路径：Embedding 语义检索** —— 配置 `DASHSCOPE_API_KEY` 后，语料分批调用 DashScope text-embedding 向量化（`CorpusEmbeddingIndex`，不可变快照原子替换，异步重建不阻塞对话），检索精度显著优于词面匹配。
- **降级路径：进程内 TF-IDF** —— 纯 Java 的 `CorpusVectorIndex`（TF-IDF × 字符 n-gram × 余弦相似度），未配 Key / 网络异常 / `APP_VECTOR_EMBEDDING=false` 时自动降级，零外部依赖仍可运行。
- 无需安装/连接任何向量数据库；启动即自动建索引（静态语料 `persona/corpus.txt` + 全部脱敏动态对话语料）。
- 对话时 `TaffyPromptService` 按用户问题召回 Top-K 相关语料片段，注入 taffy 的 system 提示词做引导。

## 用户针对性调教说明

- 注册后得到唯一识别码（登记序号从 0 起 + Luhn 校验位，形如 `00` / `18`，展示为「0 号雏草姬」「1 号雏草姬」）。
- 聊天时把识别码作为 `userId` 参数传入，后端按档案把昵称/爱好/生日/职业等注入 system，实现按用户差异化回应。

---

## 中英双语切换说明

- **前端**：`js/i18n.js` 内置中英双字典，静态文案通过 `data-i18n` / `data-i18n-ph` / `data-i18n-title` 属性挂载，动态文案经 `TaffyI18n.t(key, params)` 取值；语言偏好存 `localStorage`（键 `taffy_lang_v1`），首次访问按 `navigator.language` 自动探测。主页顶栏与登录页右上角的语言按钮（EN / 中）一键切换，切换后整页即时刷新。
- **前后端联动**：`i18n.js` 全局拦截 `fetch`，为每个请求自动附带 `Accept-Language: zh-CN | en`；后端 `util/Messages.java` 按 `lang` 参数或 `Accept-Language` 头判定语言，控制器错误/提示文案返回对应语言版本。
- **AI 回复语言**：英文界面下，主对话/带话/主动发言/问候推荐等提示词末尾追加「用英文回复」指令，taffy 保持人设与口癖以英文作答；切回中文即恢复中文回复。

---

## 前端说明

前端是原生实现（无构建工具），`index.html` 仅含语义化骨架，样式与脚本已拆分：

- `css/style.css`：深色/浅色主题、响应式、Markdown 渲染样式、弹幕层、登录注册面板。
- `js/app.js`：SSE 流式接收、多会话管理、轻量 Markdown 渲染（含 XSS 转义）、用户登录/注册、在线状态与退出登录、塔菲主动发言（60s 无输入 → 20% 概率）、小菲弹幕（随机取主对话文段 → 请求小菲 → 页面上层滚动）、群聊（**EventSource 实时推送** + 2s 轮询降级兜底，按 id 去重；@超级小菲 时展示小菲作答）。

仅需在浏览器打开部署后的页面（`http://localhost:8080`）即可，无需静态资源打包。登录/注册在独立页面 `login.html`（首屏无强制弹窗）；未登录进入主页时，taffy 会先发一条「提醒登录」的问候（内含跳转登录的链接），已登录则直接给出正常问候。登录态持久化在浏览器 `localStorage`，刷新/重启仍保持登录，恢复登录时会向后端同步「在线」状态；侧栏「退出登录」按钮调用 `/offline` 取消登录并回到游客。主页侧栏底部「雏草姬」可随时点击跳转到登录页切换账号或编辑资料；点侧栏「小菲弹幕」开启弹幕层。

> 主动发言：登录且在线时，若 **60 秒**没有任何输入，塔菲会以 **20% 概率**基于上文主动挑起一条话题（请求 `/ai/proactive`），并作为消息追加到当前会话、持久化到后端。塔菲发言遵循「只以 N 号雏草姬称呼、绝不喊用户昵称」，开头欢迎语同样不出现昵称。

---

## 测试

单元测试位于 `src/test/java`（JUnit 5 + Mockito，纯内存不起 Spring 上下文），覆盖核心工具与业务：识别码编解码 / SQL 净化 / 提示词防护 / 登录限流 / TF-IDF 与 Embedding 索引 / 动态语料脱敏 / 用户、会话、群聊业务 / 对话记忆仓储。

```bash
mvn test
```

---

## SECURITY

依赖安全说明见 [SECURITY.md](./SECURITY.md)。

---
---

<a id="english"></a>

# tfyai (English)

[中文](#tfyai) | **English**

A demo project of **taffy-persona AI chat** built on **Spring AI Alibaba (DashScope / Qwen)**, featuring user registration, corpus vector guidance, and Xiaofei danmaku — with **Chinese/English bilingual switching on both frontend and backend**.

- Backend: Spring Boot 3.5 + Spring AI 1.0 + MyBatis + MySQL + Druid
- Frontend: plain HTML/CSS/JS static pages (no build step, served from `src/main/resources/static`)
- Personas: Taffy (main persona in `persona/taffy.txt`); sub-AI "Xiaofei" (an 8-year-old version) in `persona/xiaofei.txt`
- Corpus vector guidance: dual-engine retrieval — DashScope Embedding semantic vectors (primary) + pure-Java in-process TF-IDF (`CorpusVectorIndex`, automatic fallback). **No Milvus / external vector DB required.**

> Feature highlights:
> 1. **Registration / Login**: 10+ profile fields (nickname, name, gender, birthday, phone, email, city, occupation, zodiac, blood type, hobbies, motto, self-introduction...). A unique code is auto-assigned as a zero-based sequence (Chick #0, Chick #1..., with a Luhn check digit) + BCrypt-hashed password; persisted to the `user` table via MyBatis.
> 2. **Corpus vector guidance**: taffy's corpus (`persona/corpus.txt`) is indexed in-process; relevant snippets are recalled per question and injected into the prompt.
> 3. **Sub-AI "Xiaofei"**: a younger (8-year-old) version of taffy that reads random conversation snippets and scrolls bilibili-style danmaku comments over the whole page.
> 4. **Per-user personalization**: users are addressed by their code; profile fields (identity / hobbies / birthday...) are dynamically injected into the prompt.
> 5. **Chicks group chat**: all chicks share one group with taffy replying to "the messages above". taffy replies at random 10~20s intervals, not to every message, jumping straight into content; when the group is quiet for a long time, taffy proactively pops up every 3~5 minutes. Mentioning **@Super Xiaofei** lets the smart 8-year-old answer that message while taffy steps aside.
> 6. **Chinese/English switching**: both the main page and the login page have a language button (EN / 中). The preference is stored in browser `localStorage` and auto-detected from the browser language on first visit. Every `fetch` automatically carries `Accept-Language`, so the backend returns localized messages, and the AI answers in English on the English interface.

---

## Tech Stack

| Layer | Technology |
| --- | --- |
| Web | Spring Boot 3.5 (Java 17) |
| AI | Spring AI Alibaba DashScope (qwen-plus) + ChatClient |
| Chat memory | Spring AI `MessageWindowChatMemory` (in-process) |
| ORM | MyBatis (`mybatis-spring-boot-starter` 3.0.3) |
| Database | MySQL + Druid connection pool |
| Frontend | Plain HTML / CSS / JS + SSE streaming (no framework) |
| i18n | Frontend `js/i18n.js` dictionaries + `data-i18n` attributes; backend `util/Messages.java` picks messages by `Accept-Language` |

> Note: the Milvus vector-store dependency exists in the pom but its auto-configuration is excluded by default, so the app starts fine without Milvus.

---

## Quick Start

### 1. Initialize the database

MySQL user `root`, password `123456` (changeable in `application.properties`):

```bash
mysql -uroot -p123456 < src/main/resources/db/schema.sql
```

The script creates the `tfyai` database and all its tables (`user` / `conversation` / `chat_message` / `group_message`).

### 2. Configure the DashScope API key (environment variable recommended)

All sensitive settings support environment-variable injection — no code changes, nothing committed:

| Env var | Description | Default |
| --- | --- | --- |
| `DASHSCOPE_API_KEY` | DashScope API key (chat + embedding) | empty (embedding falls back to TF-IDF) |
| `APP_JWT_SECRET` | JWT signing secret (must change in production, ≥32 chars) | dev placeholder |
| `APP_PERSONA_TAFFY` / `APP_PERSONA_XIAOFEI` / `APP_PERSONA_SUPER_XIAOFEI` / `APP_PERSONA_CORPUS` | Persona/corpus file paths, supporting `classpath:` and `file:` prefixes | built-in classpath files |
| `APP_VECTOR_EMBEDDING` | Whether to enable embedding semantic retrieval | `true` |
| `APP_GROUP_REPLY_POOL_SIZE` / `APP_GROUP_REPLY_QUEUE_CAPACITY` | Group-reply thread pool size / queue capacity | `2` / `64` |

PowerShell example:

```powershell
$env:DASHSCOPE_API_KEY = "sk-your-key"
```

You may also fill them directly in `application.properties` (local debugging only).

### 3. Run

```bash
mvn spring-boot:run
# or
java -jar target/tfyai-0.0.1-SNAPSHOT.jar
```

Then open <http://localhost:8080>.

---

## Project Structure

```
src/main/java/com/tfyai
├── TfyaiApplication.java             # entry point
├── config
│   ├── PersonaProvider.java          # taffy persona (persona/taffy.txt)
│   ├── XiaofeiProvider.java          # Xiaofei (8 y/o) persona (persona/xiaofei.txt)
│   ├── SuperXiaofeiProvider.java     # Super Xiaofei persona (persona/super_xiaofei.txt)
│   ├── CorpusProvider.java           # corpus (persona/corpus.txt)
│   └── GroupChatScheduler.java       # group chat timer (taffy replies at random 10~20s)
├── controller
│   ├── ChatController.java           # taffy main chat (vector guidance + personalization + streaming)
│   ├── XiaofeiController.java        # Xiaofei danmaku sub-AI (/ai/xiaofei/danmaku)
│   ├── RelayController.java          # message relay (/ai/relay|intent)
│   ├── ProactiveController.java      # proactive messages (/ai/proactive)
│   ├── UserController.java           # register/login/profile (/api/users)
│   ├── VectorController.java         # corpus vector guidance (/api/vector/reindex|retrieve)
│   ├── ConversationController.java   # conversation management
│   └── GroupChatController.java      # chicks group chat (/api/group/*)
├── service
│   ├── UserService.java              # user business (codes, BCrypt)
│   ├── TaffyPromptService.java       # assembles system prompt (persona + personalization + corpus)
│   ├── SuperXiaofeiPromptService.java# assembles Super Xiaofei system prompt
│   ├── CorpusVectorService.java      # corpus vector service (Embedding + TF-IDF dual engine)
│   ├── CorpusVectorIndex.java        # in-process TF-IDF char n-gram retrieval (fallback)
│   ├── CorpusEmbeddingIndex.java     # embedding semantic index (immutable snapshot, cosine search)
│   ├── GroupEventBroadcaster.java    # group SSE broadcaster (subscribe/push/replay/heartbeat)
│   ├── LoginRateLimiter.java         # login failure rate limiting (threshold lockout)
│   ├── DynamicCorpusService.java     # dynamic corpus (chat messages into the pool, anonymized)
│   ├── GroupChatService.java         # group chat business (send/history/replies)
│   └── ConversationService.java      # conversation business
├── mapper
│   ├── UserMapper.java
│   ├── ConversationMapper.java
│   ├── ChatMessageMapper.java
│   └── GroupMessageMapper.java
├── memory
│   └── MysqlChatMemoryRepository.java# chat memory (MySQL persistence)
├── util
│   ├── UserIdCodec.java              # user code codec (zero-based sequence + Luhn check digit)
│   ├── SqlSafety.java                # SQL injection detection & sanitization
│   └── Messages.java                 # i18n helper (message selection by Accept-Language / English reply directive)
└── domain
    ├── User.java / Conversation.java / ChatMessage.java
    ├── GroupMessage.java             # group message entity (USER/TAFFY/SUPER_XIAOFEI)
    └── dto/                          # request DTOs

src/main/resources
├── application.properties            # port / DashScope / datasource / MyBatis
├── banner.txt
├── persona/
│   ├── taffy.txt                     # taffy persona (system prompt, externalized)
│   ├── xiaofei.txt                   # Xiaofei (8 y/o) persona
│   ├── super_xiaofei.txt             # Super Xiaofei persona
│   └── corpus.txt                    # corpus (vector guidance + danmaku pool)
├── db/schema.sql                     # schema script (user / conversation / chat_message / group_message)
├── mapper/*.xml                      # MyBatis SQL
└── static/                           # frontend static pages (served by Spring Boot)
    ├── index.html                    # chat page (semantic skeleton, includes danmaku layer)
    ├── login.html                    # standalone login / register page
    ├── taffy.gif / taffy2.gif        # taffy animated assets
    ├── css/
    │   ├── style.css                 # main page styles
    │   └── login.css                 # login / register styles
    └── js/
        ├── app.js                    # main page logic (streaming / sessions / user / danmaku / relay)
        ├── login.js                  # login / register logic
        ├── theme.js                  # light/dark theme switching
        └── i18n.js                   # zh/en switching (dictionaries + data-i18n + Accept-Language interceptor)
```

---

## API Overview

### AI Chat (taffy)

| Method | Path | Description |
| --- | --- | --- |
| GET/POST | `/ai/chat?q=hello&userId=18` | Single-shot chat; `userId` is the user code (personalization); returns `{question, answer}` |
| GET/POST | `/ai/chat/stream?q=hello&userId=18` | Streaming chat (SSE, `text/event-stream`) |
| POST | `/ai/memory/clear` | Clear chat memory |
| POST | `/ai/proactive?conversationId=1&userId=18` | taffy proactively starts a topic from context (online users only; persisted as an ASSISTANT message) |

### Chicks Group Chat (everyone shares one group; taffy spans the whole group)

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/group/history?limit=50` | Fetch recent group messages (ascending, sender labels, no nicknames) |
| GET | `/api/group/events?afterId=0` | **SSE real-time push** of new group messages (auto-reconnect; primary frontend path) |
| GET | `/api/group/poll?afterId=123&limit=100` | Incremental polling (2s fallback when SSE is unavailable) |
| POST | `/api/group/send?userId=18&content=...` | Send a message as the current chick (userId = code; triggers an immediate reply) |
| POST | `/api/group/proactive` | Trigger one "reply to the messages above" immediately (debug; returns noop when nothing to answer) |

> Group behavior: no nicknames are used (always "Chick #N"); after each chick message, taffy replies **immediately one by one** (only the first message of the same person during generation is answered; later ones are folded in). Replies run on a bounded-queue thread pool (configurable via `app.group.reply.*`), with `GroupChatScheduler` pumping every 2s as a safety net. New messages are pushed via `/api/group/events` SSE. **@Super Xiaofei** in a message makes Super Xiaofei answer it (`sender_type=SUPER_XIAOFEI`) while taffy steps aside.

### Users (register / login / profile / online status)

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/users/register` | Register with 10+ profile fields; assigns a unique code + BCrypt password; returns `{code, user}` |
| POST | `/api/users/login` | Login with `{code, password}`; marks the user online |
| GET | `/api/users/{code}` | Get profile by code (includes `isOnline`/`lastActiveAt`) |
| PUT | `/api/users/{code}` | Update profile |
| POST | `/api/users/{code}/online` | Mark online (login / heartbeat / page resume) |
| POST | `/api/users/{code}/offline` | Mark offline (logout) |

### Corpus Vector Guidance (in-process)

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/vector/reindex` | Rebuild the corpus vector index; returns `{indexed, enabled, engine}` |
| POST | `/api/vector/retrieve` | Recall relevant corpus by `{query, topK}`; returns `{hits, enabled, engine}` (`engine`: `embedding`/`tfidf`) |

### Xiaofei (sub-AI danmaku)

| Method | Path | Description |
| --- | --- | --- |
| POST | `/ai/xiaofei/danmaku` | body `{text: conversation snippet}` → returns one short 8-year-old Xiaofei danmaku comment `{comment}` |

### Conversations (MySQL persistence)

| Method | Path | Description |
| --- | --- | --- |
| GET/POST/PUT/DELETE | `/api/conversations...` | Conversation management (list/create/messages/title/delete) |

---

## Corpus Vector Guidance (Dual Engine)

- **Primary: Embedding semantic retrieval** — with `DASHSCOPE_API_KEY` configured, the corpus is batch-vectorized via DashScope text-embedding (`CorpusEmbeddingIndex`, immutable snapshot with atomic replacement; async rebuild never blocks chats). Accuracy is significantly better than lexical matching.
- **Fallback: in-process TF-IDF** — pure-Java `CorpusVectorIndex` (TF-IDF × char n-gram × cosine similarity). Automatically used when the key is missing, the network fails, or `APP_VECTOR_EMBEDDING=false`; zero external dependencies.
- No vector database installation or connection is needed; the index builds automatically at startup (static corpus `persona/corpus.txt` + all anonymized dynamic conversation corpus).
- During chats, `TaffyPromptService` recalls Top-K relevant snippets per user question and injects them into taffy's system prompt.

## Per-User Personalization

- After registration, each user gets a unique code (zero-based sequence + Luhn check digit, e.g. `00` / `18`, displayed as "Chick #0" / "Chick #18").
- Pass the code as the `userId` parameter when chatting; the backend injects nickname/hobbies/birthday/occupation etc. into the system prompt per profile, differentiating responses per user.

---

## Chinese/English Switching

- **Frontend**: `js/i18n.js` ships full zh/en dictionaries. Static text is bound via `data-i18n` / `data-i18n-ph` / `data-i18n-title` attributes; dynamic text goes through `TaffyI18n.t(key, params)`. The preference is stored in `localStorage` (key `taffy_lang_v1`) and auto-detected from `navigator.language` on first visit. The language button (EN / 中) in the main page top bar and the login page header switches instantly and refreshes the whole page.
- **Frontend-backend coordination**: `i18n.js` wraps `fetch` globally so every request carries `Accept-Language: zh-CN | en`; backend `util/Messages.java` resolves the language from the `lang` parameter or the `Accept-Language` header, and controllers return the matching localized messages.
- **AI reply language**: on the English interface, a "reply in English" directive is appended to the prompts of main chat / relay / proactive messages / greetings. taffy keeps her persona and quirks while answering in English; switching back to Chinese restores Chinese replies.

---

## Frontend Notes

The frontend is a native implementation (no build tools). `index.html` contains only a semantic skeleton; styles and scripts are split out:

- `css/style.css`: dark/light themes, responsive layout, Markdown rendering styles, danmaku layer, login/register panel.
- `js/app.js`: SSE streaming, multi-session management, lightweight Markdown rendering (with XSS escaping), login/registration, online status & logout, taffy proactive messages (60s idle → 20% chance), Xiaofei danmaku (random conversation snippet → Xiaofei API → scrolling over the page), group chat (**EventSource real-time push** + 2s polling fallback, deduped by id; shows Super Xiaofei's answer on @mentions).

Just open the deployed page (`http://localhost:8080`) in a browser — no static asset bundling required. Login/register lives on the standalone `login.html` (no forced popup on first screen). When entering the main page without logging in, taffy first sends a "please log in" greeting (with a link to the login page); logged-in users get a normal greeting directly. Login state persists in browser `localStorage` across refresh/restart, and "online" is synced to the backend on restore; the sidebar "Log out" button calls `/offline` and returns you to guest mode. The "Chick" entry at the bottom of the sidebar jumps to the login page to switch accounts or edit your profile; "Xiaofei Danmaku" in the sidebar toggles the danmaku layer.

> Proactive messages: while logged in and online, if there is **no input for 60 seconds**, taffy has a **20% chance** to start a topic from context (via `/ai/proactive`), appended to the current conversation and persisted. taffy always addresses users as "Chick #N" and never by nickname — including the welcome greeting.

---

## Tests

Unit tests live in `src/test/java` (JUnit 5 + Mockito, pure in-memory without a Spring context), covering core utilities and business logic: user code codec / SQL sanitization / prompt guard / login rate limiting / TF-IDF & embedding indexes / dynamic corpus anonymization / user, conversation and group chat services / chat memory repository.

```bash
mvn test
```

---

## SECURITY

See [SECURITY.md](./SECURITY.md) for dependency security notes.
