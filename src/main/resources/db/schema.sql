-- =====================================================================
-- tfyai 数据库初始化脚本
-- 使用方法：
--   mysql -uroot -p < schema.sql
-- 或等价地手动执行下面的语句。
-- =====================================================================

CREATE DATABASE IF NOT EXISTS tfyai
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE tfyai;

-- 注册用户（雏草姬档案）：识别码自增 + 校验位，密码 BCrypt 存储
CREATE TABLE IF NOT EXISTS `user` (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键(物理自增)',
  code          VARCHAR(16)     NULL COMMENT '唯一识别码(注册后由自增id+校验位生成并回填,登记序号从0起,如 00/18)',
  password_hash VARCHAR(72)     NOT NULL COMMENT 'BCrypt 密码哈希',
  nickname      VARCHAR(64)     NOT NULL COMMENT '昵称',
  real_name     VARCHAR(64)     DEFAULT NULL COMMENT '姓名',
  gender        VARCHAR(16)     DEFAULT NULL COMMENT '性别',
  birthday      VARCHAR(32)     DEFAULT NULL COMMENT '生日',
  phone         VARCHAR(32)     DEFAULT NULL COMMENT '手机号',
  email         VARCHAR(128)    DEFAULT NULL COMMENT '邮箱',
  city          VARCHAR(64)     DEFAULT NULL COMMENT '城市',
  occupation    VARCHAR(64)     DEFAULT NULL COMMENT '职业',
  constellation VARCHAR(16)     DEFAULT NULL COMMENT '星座',
  blood_type    VARCHAR(8)      DEFAULT NULL COMMENT '血型',
  motto         VARCHAR(255)    DEFAULT NULL COMMENT '座右铭',
  self_intro    TEXT            DEFAULT NULL COMMENT '自我介绍',
  hobbies       VARCHAR(255)    DEFAULT NULL COMMENT '爱好(逗号分隔)',
  created_at    BIGINT          NOT NULL COMMENT '注册时间(毫秒时间戳)',
  is_online     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '在线状态:1在线/0离线',
  last_active_at BIGINT         DEFAULT NULL COMMENT '最后活跃时间(毫秒时间戳)',
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COMMENT='注册用户(雏草姬)';

-- 对话会话（多会话维度）
CREATE TABLE IF NOT EXISTS conversation (
  id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键/会话ID',
  user_id    BIGINT UNSIGNED DEFAULT NULL COMMENT '所属用户ID(识别码物理ID),可空=游客',
  title      VARCHAR(128) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
  mode       VARCHAR(16)  NOT NULL DEFAULT 'taffy' COMMENT '会话人设模式: taffy=塔菲 / super=超级小菲',
  created_at BIGINT       NOT NULL COMMENT '创建时间(毫秒时间戳)',
  updated_at BIGINT       NOT NULL COMMENT '最后更新时间(毫秒时间戳)',
  PRIMARY KEY (id),
  KEY idx_updated (updated_at),
  KEY idx_user (user_id)
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COMMENT='对话会话';

-- 对话消息（用户 + AI，用于前端展示与 AI 上下文记忆）
CREATE TABLE IF NOT EXISTS chat_message (
  id              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  conversation_id BIGINT      NOT NULL COMMENT '所属会话ID',
  message_type    VARCHAR(32) NOT NULL COMMENT '消息类型: USER/ASSISTANT/SYSTEM/TOOL',
  content         TEXT        NOT NULL COMMENT '消息文本内容',
  created_at      BIGINT      NOT NULL COMMENT '创建时间(毫秒时间戳)',
  PRIMARY KEY (id),
  KEY idx_conversation (conversation_id, created_at)
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COMMENT='对话消息';

-- 群聊消息（所有雏草姬共用一个群；taffy 贯通全局，随机 3~5 分钟主动冒泡）
-- sender_type: USER=雏草姬（sender_user_id 必填）/ TAFFY=塔菲（sender_user_id 为 NULL）/ SUPER_XIAOFEI=超级小菲（sender_user_id 为 NULL，@超级小菲 时回答）
CREATE TABLE IF NOT EXISTS group_message (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  sender_type    VARCHAR(16)   NOT NULL COMMENT '发送方类型: USER/TAFFY',
  sender_user_id BIGINT UNSIGNED DEFAULT NULL COMMENT '发送者用户物理ID(USER 必填,TAFFY 为 NULL)',
  content        TEXT          NOT NULL COMMENT '消息内容',
  created_at     BIGINT        NOT NULL COMMENT '创建时间(毫秒时间戳)',
  PRIMARY KEY (id),
  KEY idx_created (created_at),
  KEY idx_sender (sender_type, sender_user_id)
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COMMENT='群聊消息(雏草姬群)';

-- =====================================================================
-- 迁移：已有库表兼容（新增列）——已存在则跳过，重复执行无害
-- =====================================================================
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user' AND COLUMN_NAME = 'is_online');
SET @sql := IF(@col = 0,
  'ALTER TABLE `user` ADD COLUMN is_online TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''在线状态:1在线/0离线'', ADD COLUMN last_active_at BIGINT DEFAULT NULL COMMENT ''最后活跃时间(毫秒时间戳)''',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 迁移：conversation 增加 user_id（分用户归属，游客为 NULL）——已存在则跳过
SET @col2 := (SELECT COUNT(*) FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation' AND COLUMN_NAME = 'user_id');
SET @sql2 := IF(@col2 = 0,
  'ALTER TABLE conversation ADD COLUMN user_id BIGINT UNSIGNED DEFAULT NULL COMMENT ''所属用户ID(识别码物理ID),可空=游客'' AFTER id, ADD KEY idx_user (user_id)',
  'SELECT 1');
PREPARE stmt2 FROM @sql2; EXECUTE stmt2; DEALLOCATE PREPARE stmt2;

-- 迁移：conversation 增加 mode（会话人设模式，taffy/super）——已存在则跳过，默认 taffy
SET @mcol := (SELECT COUNT(*) FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation' AND COLUMN_NAME = 'mode');
SET @msql := IF(@mcol = 0,
  'ALTER TABLE conversation ADD COLUMN mode VARCHAR(16) NOT NULL DEFAULT ''taffy'' COMMENT ''会话人设模式: taffy=塔菲 / super=超级小菲'' AFTER title',
  'SELECT 1');
PREPARE mstmt FROM @msql; EXECUTE mstmt; DEALLOCATE PREPARE mstmt;
