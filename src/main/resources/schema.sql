-- ERZHI Extract Database Schema
-- Database: erzhi

CREATE DATABASE IF NOT EXISTS erzhi DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE erzhi;

-- 微信小程序用户
CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `openid` VARCHAR(64) NOT NULL COMMENT '微信openid',
    `unionid` VARCHAR(64) DEFAULT NULL COMMENT '微信unionid',
    `session_key` VARCHAR(64) DEFAULT NULL COMMENT '会话密钥',
    `nickname` VARCHAR(100) DEFAULT NULL COMMENT '昵称',
    `avatar_url` VARCHAR(500) DEFAULT NULL COMMENT '头像URL',
    `role` TINYINT NOT NULL DEFAULT 1 COMMENT '角色: 0=管理员, 1=普通用户',
    `last_login_at` DATETIME DEFAULT NULL COMMENT '最后登录时间',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_openid` (`openid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='微信小程序用户';

-- 视频提取记录
CREATE TABLE IF NOT EXISTS `video_record` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT DEFAULT NULL COMMENT '用户ID',
    `openid` VARCHAR(64) DEFAULT NULL COMMENT '用户openid',
    `platform` VARCHAR(20) NOT NULL COMMENT '平台: douyin/xiaohongshu/bilibili/kuaishou/youtube/weixin',
    `source_url` VARCHAR(1000) NOT NULL COMMENT '原始输入URL',
    `normalized_url` VARCHAR(500) DEFAULT NULL COMMENT '标准化后的URL',
    `video_id` VARCHAR(128) DEFAULT NULL COMMENT '平台视频ID',
    `title` VARCHAR(500) DEFAULT NULL COMMENT '标题',
    `description` TEXT DEFAULT NULL COMMENT '描述',
    `poster` VARCHAR(1000) DEFAULT NULL COMMENT '封面图URL',
    `duration` INT DEFAULT NULL COMMENT '时长(秒)',
    `width` INT DEFAULT NULL COMMENT '视频宽度',
    `height` INT DEFAULT NULL COMMENT '视频高度',
    `post_type` VARCHAR(20) DEFAULT NULL COMMENT '类型: video / image-text',
    `author_name` VARCHAR(200) DEFAULT NULL COMMENT '作者名称',
    `author_avatar` VARCHAR(1000) DEFAULT NULL COMMENT '作者头像',
    `download_links` JSON DEFAULT NULL COMMENT '下载链接JSON',
    `raw_data` JSON DEFAULT NULL COMMENT '原始爬取数据',
    `success` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否成功提取',
    `error_msg` VARCHAR(500) DEFAULT NULL COMMENT '失败原因',
    `ip_address` VARCHAR(45) DEFAULT NULL COMMENT '请求IP',
    `elapsed_ms` INT DEFAULT NULL COMMENT '耗时(毫秒)',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX `idx_user_id` (`user_id`),
    INDEX `idx_openid` (`openid`),
    INDEX `idx_platform` (`platform`),
    INDEX `idx_video_id` (`video_id`),
    INDEX `idx_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频提取记录';

-- 微信Cookie存储
CREATE TABLE IF NOT EXISTS `weixin_cookie` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `cookie_name` VARCHAR(100) NOT NULL COMMENT 'Cookie名称',
    `cookie_value` VARCHAR(1000) NOT NULL COMMENT 'Cookie值',
    `domain` VARCHAR(200) DEFAULT '.qq.com' COMMENT '域名',
    `path` VARCHAR(200) DEFAULT '/' COMMENT '路径',
    `expires` BIGINT DEFAULT NULL COMMENT '过期时间戳',
    `http_only` TINYINT(1) DEFAULT 0 COMMENT '是否HttpOnly',
    `secure` TINYINT(1) DEFAULT 0 COMMENT '是否Secure',
    `same_site` VARCHAR(20) DEFAULT NULL COMMENT 'SameSite属性',
    `batch_id` VARCHAR(64) DEFAULT NULL COMMENT '批次ID',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX `idx_cookie_name` (`cookie_name`),
    INDEX `idx_batch_id` (`batch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='微信视频号Cookie';

-- 搜索历史
CREATE TABLE IF NOT EXISTS `search_history` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT DEFAULT NULL COMMENT '用户ID',
    `openid` VARCHAR(64) DEFAULT NULL COMMENT 'openid',
    `query` VARCHAR(200) NOT NULL COMMENT '搜索关键词',
    `total_results` INT DEFAULT 0 COMMENT '总结果数',
    `bilibili_count` INT DEFAULT 0 COMMENT 'B站结果数',
    `bing_count` INT DEFAULT 0 COMMENT 'Bing结果数',
    `youtube_count` INT DEFAULT 0 COMMENT 'YouTube结果数',
    `elapsed_ms` INT DEFAULT NULL COMMENT '搜索耗时',
    `ip_address` VARCHAR(45) DEFAULT NULL COMMENT '请求IP',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX `idx_user_id` (`user_id`),
    INDEX `idx_openid` (`openid`),
    INDEX `idx_query` (`query`),
    INDEX `idx_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='搜索历史';

-- 限流记录
CREATE TABLE IF NOT EXISTS `rate_limit` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `identifier` VARCHAR(128) NOT NULL COMMENT '标识(key): IP或openid',
    `endpoint` VARCHAR(50) NOT NULL COMMENT '接口路径',
    `window_start` DATETIME NOT NULL COMMENT '当前窗口起始时间',
    `count` INT NOT NULL DEFAULT 0 COMMENT '当前窗口请求次数',
    `max_count` INT NOT NULL DEFAULT 10 COMMENT '窗口最大请求次数',
    `window_seconds` INT NOT NULL DEFAULT 60 COMMENT '窗口时长(秒)',
    `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_identifier_endpoint_window` (`identifier`, `endpoint`, `window_start`),
    INDEX `idx_window_start` (`window_start`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API限流记录';

-- 平台启停配置
CREATE TABLE IF NOT EXISTS `platform_config` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `platform_key` VARCHAR(32)  NOT NULL COMMENT '平台标识: douyin/xiaohongshu/bilibili/kuaishou/youtube/weixin',
    `enabled`      TINYINT      NOT NULL DEFAULT 1 COMMENT '0=停用, 1=启用',
    `updated_at`   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_platform_key` (`platform_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台启停配置';

-- 预填充 6 个平台，默认全部启用（使用 IGNORE 避免重复插入报错）
INSERT IGNORE INTO `platform_config` (`platform_key`, `enabled`) VALUES
('douyin', 1),
('xiaohongshu', 1),
('bilibili', 1),
('kuaishou', 1),
('youtube', 1),
('weixin', 1);
