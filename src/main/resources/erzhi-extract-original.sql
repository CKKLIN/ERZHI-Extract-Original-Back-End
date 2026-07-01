/*
 Navicat Premium Dump SQL

 Source Server         : local-mysql8.0.43
 Source Server Type    : MySQL
 Source Server Version : 80043 (8.0.43)
 Source Host           : localhost:3308
 Source Schema         : erzhi-extract-original

 Target Server Type    : MySQL
 Target Server Version : 80043 (8.0.43)
 File Encoding         : 65001

 Date: 01/07/2026 10:20:22
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for platform_config
-- ----------------------------
DROP TABLE IF EXISTS `platform_config`;
CREATE TABLE `platform_config`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `enabled` int NOT NULL,
  `platform_key` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `UK_q3p01wd5vkljfggp47sqrn6pl`(`platform_key` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of platform_config
-- ----------------------------
INSERT INTO `platform_config` VALUES (1, 1, 'douyin', '2026-07-01 02:10:52.114782');
INSERT INTO `platform_config` VALUES (2, 1, 'xiaohongshu', '2026-06-30 08:53:01.839722');
INSERT INTO `platform_config` VALUES (3, 1, 'bilibili', '2026-06-30 08:53:01.844725');
INSERT INTO `platform_config` VALUES (4, 1, 'kuaishou', '2026-06-30 08:53:01.849115');
INSERT INTO `platform_config` VALUES (5, 1, 'youtube', '2026-06-30 08:53:01.854116');
INSERT INTO `platform_config` VALUES (6, 0, 'weixin', '2026-06-30 08:54:43.681869');

-- ----------------------------
-- Table structure for rate_limit
-- ----------------------------
DROP TABLE IF EXISTS `rate_limit`;
CREATE TABLE `rate_limit`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `count` int NOT NULL,
  `endpoint` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `identifier` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `max_count` int NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `window_seconds` int NOT NULL,
  `window_start` datetime(6) NOT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_identifier_endpoint_window`(`identifier` ASC, `endpoint` ASC, `window_start` ASC) USING BTREE,
  INDEX `idx_window_start`(`window_start` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 30 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of rate_limit
-- ----------------------------
INSERT INTO `rate_limit` VALUES (28, 1, '/api/video/info', 'ip:0:0:0:0:0:0:0:1', 5, '2026-06-30 08:53:59.179545', 60, '2026-06-30 08:53:00.000000');
INSERT INTO `rate_limit` VALUES (29, 1, '/api/video/info', 'ip:0:0:0:0:0:0:0:1', 5, '2026-06-30 08:54:59.200754', 60, '2026-06-30 08:54:00.000000');

-- ----------------------------
-- Table structure for search_history
-- ----------------------------
DROP TABLE IF EXISTS `search_history`;
CREATE TABLE `search_history`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `bilibili_count` int NULL DEFAULT NULL,
  `bing_count` int NULL DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `elapsed_ms` int NULL DEFAULT NULL,
  `ip_address` varchar(45) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `openid` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `query` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `total_results` int NULL DEFAULT NULL,
  `user_id` bigint NULL DEFAULT NULL,
  `youtube_count` int NULL DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE,
  INDEX `idx_openid`(`openid` ASC) USING BTREE,
  INDEX `idx_query`(`query` ASC) USING BTREE,
  INDEX `idx_created_at`(`created_at` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of search_history
-- ----------------------------

-- ----------------------------
-- Table structure for user
-- ----------------------------
DROP TABLE IF EXISTS `user`;
CREATE TABLE `user`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `avatar_url` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `last_login_at` datetime(6) NULL DEFAULT NULL,
  `nickname` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `openid` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `session_key` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `unionid` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  `role` int NOT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `UK_bpouh13r5970grppm1u0a5lu`(`openid` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 2 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user
-- ----------------------------
INSERT INTO `user` VALUES (1, NULL, '2026-06-29 07:43:18.498711', '2026-06-30 02:34:17.994895', NULL, 'ojFWn6yM9VzuSZigbbFXmLgDCu3Q', 'FRH4g4xA2ia62US/SAGnvw==', NULL, '2026-06-30 02:34:18.013366', 0);

-- ----------------------------
-- Table structure for video_record
-- ----------------------------
DROP TABLE IF EXISTS `video_record`;
CREATE TABLE `video_record`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `author_avatar` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `author_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `description` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
  `download_links` json NULL,
  `duration` int NULL DEFAULT NULL,
  `elapsed_ms` int NULL DEFAULT NULL,
  `error_msg` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `height` int NULL DEFAULT NULL,
  `ip_address` varchar(45) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `normalized_url` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `openid` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `platform` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `post_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `poster` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `raw_data` json NULL,
  `source_url` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `success` bit(1) NOT NULL,
  `title` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `user_id` bigint NULL DEFAULT NULL,
  `video_id` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `width` int NULL DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE,
  INDEX `idx_openid`(`openid` ASC) USING BTREE,
  INDEX `idx_platform`(`platform` ASC) USING BTREE,
  INDEX `idx_video_id`(`video_id` ASC) USING BTREE,
  INDEX `idx_created_at`(`created_at` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 23 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of video_record
-- ----------------------------
INSERT INTO `video_record` VALUES (1, NULL, NULL, '2026-06-29 08:25:35.515980', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说 - 无言说剧于20260625发布在抖音，已经收获了32.8万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v95-web-sz.douyinvod.com/969e78df67d30cebd136f5090ddc8290/6a42594a/video/tos/cn/tos-cn-ve-15/oQVSINFbdbDkifR9ARDAEjP89JqgWBcARSEmfg/?a=6383&br=829&bt=829&btag=c0000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100B_100H_100K_100o_100w&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782721526&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrK~SIpuRka8mV1zljVhWL6&l=202606291625254855E1640844DFF9E6B5&lr=all&mime_type=video_mp4&qs=1&rc=aDNmZjdnZTY6NGVnNjwzNkBpanlmZXg5cnNsOzMzNGkzM0A1YzA0LWBjXjExLzYtLy0yYSMzZmIvMmQ0ZXJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"829 Kbps\"}}', 0, 18190, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/-ZOSKiViKiA/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/-ZOSKiViKiA/', b'1', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (2, NULL, NULL, '2026-06-29 08:26:04.093002', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说 - 无言说剧于20260625发布在抖音，已经收获了32.8万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v95-web-sz.douyinvod.com/edb11b637e0dbb89f1ffd306f71157f9/6a425966/video/tos/cn/tos-cn-ve-15/oQVSINFbdbDkifR9ARDAEjP89JqgWBcARSEmfg/?a=6383&br=829&bt=829&btag=c0000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100H_100K_100o_100w_100B&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782721554&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrKFpIpuRka8mV1zljVhWL6&l=202606291625543BF453EFE9F47AB4FEA4&lr=all&mime_type=video_mp4&qs=1&rc=aDNmZjdnZTY6NGVnNjwzNkBpanlmZXg5cnNsOzMzNGkzM0A1YzA0LWBjXjExLzYtLy0yYSMzZmIvMmQ0ZXJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"829 Kbps\"}}', 0, 18267, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/-ZOSKiViKiA/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/-ZOSKiViKiA/', b'1', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (3, NULL, NULL, '2026-06-29 08:26:51.214395', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说 - 无言说剧于20260625发布在抖音，已经收获了32.8万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v95-web-sz.douyinvod.com/91899f56a21384a4000cf486e3008054/6a425994/video/tos/cn/tos-cn-ve-15/oQVSINFbdbDkifR9ARDAEjP89JqgWBcARSEmfg/?a=6383&br=829&bt=829&btag=c0000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100H_100K_100o_100w_100B&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782721600&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrKaXIpuRka8mV1zljVhWL6&l=202606291626400D27B6F533F0DBDB3E49&lr=all&mime_type=video_mp4&qs=1&rc=aDNmZjdnZTY6NGVnNjwzNkBpanlmZXg5cnNsOzMzNGkzM0A1YzA0LWBjXjExLzYtLy0yYSMzZmIvMmQ0ZXJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"829 Kbps\"}}', 0, 17859, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/-ZOSKiViKiA/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/-ZOSKiViKiA/', b'1', '小伙惨遭公司裁员，不料他仅用一招就反向拿捏老板。#抖音精选 #好剧推荐 #影视解说', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (4, NULL, NULL, '2026-06-29 08:28:35.423758', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普 - 即录观世界于20260402发布在抖音，已经收获了2371.1万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v95-web-sz.douyinvod.com/db6e7c0fa2c174eaf06b97f75336cb3f/6a425a98/video/tos/cn/tos-cn-ve-15/a12db55cba4846c9ac4dc1a3c9c26af3/?a=6383&br=2754&bt=2754&btag=80000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100o_100w_100B_100H_100K&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782721705&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrKgUIpuRka8mV1zljVhWL6&l=20260629162825A7D609D5AF3E07B2311E&lr=all&mime_type=video_mp4&qs=1&rc=ZDVpNzQ4O2Y2ZjZpZDc6aEBpajd2d3Y5cm9xOjMzNGkzM0BgYjMwNV80X2IxX2AwNDMtYSNgb2RgMmRzZDNhLS1kLWFzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"2.8 Mbps\"}}', 0, 18013, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/MidiYBXaWrM/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/MidiYBXaWrM/', b'1', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (5, NULL, NULL, '2026-06-29 08:38:29.693788', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普 - 即录观世界于20260402发布在抖音，已经收获了2371.2万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v26-webe.douyinvod.com/c50c179e9f39a482fe805a1545cb870e/6a425cec/video/tos/cn/tos-cn-ve-15/a12db55cba4846c9ac4dc1a3c9c26af3/?a=6383&br=2754&bt=2754&btag=c0000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100w_100B_100H_100K_100o&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782722301&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=iXM36qnmoss1CG15g3NQjViZn37bKQJEpvzXdug3m09NTAQ9H6KM&l=20260629163821293450089D4E2B0FB13B&lr=all&mime_type=video_mp4&qs=1&rc=ZDVpNzQ4O2Y2ZjZpZDc6aEBpajd2d3Y5cm9xOjMzNGkzM0BgYjMwNV80X2IxX2AwNDMtYSNgb2RgMmRzZDNhLS1kLWFzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"2.8 Mbps\"}}', 0, 21093, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/MidiYBXaWrM/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/MidiYBXaWrM/', b'1', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (6, NULL, NULL, '2026-06-29 08:39:46.616134', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普 - 即录观世界于20260402发布在抖音，已经收获了2371.2万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v11-weba.douyinvod.com/077c6bbce12ad67729ab4749cb752c62/6a425d37/video/tos/cn/tos-cn-ve-15/a12db55cba4846c9ac4dc1a3c9c26af3/?a=6383&br=2754&bt=2754&btag=80000e00038000&cd=0%7C0%7C0%7C3&ch=26&cquery=100B_100H_100K_100o_100w&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782722376&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrK0AIpuRka8mV1zljVhWL6&l=20260629163936E02E5010E7AA7BB77228&lr=all&mime_type=video_mp4&qs=1&rc=ZDVpNzQ4O2Y2ZjZpZDc6aEBpajd2d3Y5cm9xOjMzNGkzM0BgYjMwNV80X2IxX2AwNDMtYSNgb2RgMmRzZDNhLS1kLWFzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"2.8 Mbps\"}}', 0, 18248, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/MidiYBXaWrM/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/MidiYBXaWrM/', b'1', '南美洲 “雨林霸主” 上演极限猎杀，生死存亡只在一瞬之间。 #南极 #北极熊 #美洲豹 #万物可爱计划 #动物科普', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (7, NULL, NULL, '2026-06-29 08:41:07.460782', '快手是一款国民级短视频App。在快手，了解真实的世界，认识有趣的人，也可以记录真实而有趣的自己。快手，拥抱每一种生活。', '{\"combined\": {\"url\": \"https://v4.oskwai.com/ksc2/JGNVV77AEjGh7Fg02LkX6Z1zZe_FTAut3NBsF6uN_8WU1t0jXSPnNG-bCRCxkDmg-XuDqDTrHh4KKoz9Mx-Oa_zMxUWjjBdD9d-heHmjwbkqo9E62q1-2InEmJTaTDq55CcBk8dikgt5hQt5M4F_tkMfwhPMGoENH4nSpYXm3iKLZ2m_eEU3hCQtn91xpU7y.mp4?pkey=AAXUIZC_tmv1rCbTLkQv5WMoJ7mpeQuj7tIfI_xPuLTIr_aKr-iM3AUcoogtphZiTK7V6gRkkOlLt3EErqU2hqUwnQ65Yc_bwpvihq1A1zmV8WwoPrAVexvJllKSOnDbv3Q&tag=1-1782722451-unknown-0-toswfqxvwm-7b72a85e514ac4bb&clientCacheKey=3xsauht7u3vaacw_b.mp4&di=e17724a&bp=10004&kwai-not-alloc=40&tt=b&ss=vps\", \"type\": \"combined\"}}', 0, 15191, NULL, 0, '0:0:0:0:0:0:0:1', 'https://www.kuaishou.com/f/X-avJyLO9VnDE2fo', NULL, 'kuaishou', 'video', '', NULL, 'https://www.kuaishou.com/f/X-avJyLO9VnDE2fo', b'1', '【快手短视频App】快手，拥抱每一种生活', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (8, 'https://i0.hdslb.com/bfs/face/b180276a5881d9ca6879e889b03002dffd92d87b.jpg', '小葵花妈妈18岁', '2026-06-29 10:29:11.997374', '最新某音fiddler抓包配置，解决fd证书无法验证、某音无法连接网路、网络错误问题。视频详细讲解；libsscronet.so修改教程！', '{\"combined\": {\"url\": \"https://upos-sz-estghw.bilivideo.com/upgcxcode/02/20/1543352002/1543352002-1-192.mp4?e=ig8euxZM2rNcNbNMhWdVhwdlhbK1hwdVhoNvNC8BqJIzNbfq9rVEuxTEnE8L5F6VnEsSTx0vkX8fqJeYTj_lta53NCM=&oi=236417610&deadline=1782736150&uipk=5&trid=203b40f4b18846f8858d586dad889beh&gen=playurlv3&os=estghw&mid=0&nbs=1&platform=html5&og=hw&upsig=63e9f3575f5ea1d0bb877942364311a6&uparams=e,oi,deadline,uipk,trid,gen,os,mid,nbs,platform,og&bvc=vod&nettype=0&bw=1930129&lrs=-1&agrr=1&buvid=&build=0&dl=0&f=h_0_0&orderid=0,1\", \"type\": \"combined\", \"quality\": \"720p\"}}', 2366, 3522, NULL, 900, '0:0:0:0:0:0:0:1', 'https://www.bilibili.com/video/BV1hy411Y7vF', NULL, 'bilibili', 'video', 'http://i0.hdslb.com/bfs/archive/86662f80b9587ef7f5a04a0ec17f78aa7cede3c2.jpg', NULL, 'https://www.bilibili.com/video/BV1hy411Y7vF', b'1', 'fiddler某音最新抓包教程', NULL, NULL, 1440);
INSERT INTO `video_record` VALUES (9, NULL, NULL, '2026-06-30 04:45:08.545567', '[未登录] 需要配置微信登录态才能获取视频下载链接。请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，然后从浏览器 DevTools → Application → Cookies 提取 cookie。', '{}', 0, 12760, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AmULOGP2jt', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AmULOGP2jt', b'1', '视频号', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (10, NULL, NULL, '2026-06-30 06:12:46.479270', '[未登录] 需要配置微信登录态才能获取视频下载链接。请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，然后从浏览器 DevTools → Application → Cookies 提取 cookie。', '{}', 0, 68774, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AuFagUMJLM', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AuFagUMJLM', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (11, NULL, NULL, '2026-06-30 06:18:00.087988', '[未登录] 需要配置微信登录态才能获取视频下载链接。请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，然后从浏览器 DevTools → Application → Cookies 提取 cookie。', '{}', 0, 69779, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AIuabPpQQ9', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AIuabPpQQ9', b'1', '视频号', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (12, NULL, NULL, '2026-06-30 06:22:24.238955', '[未登录] 需要配置微信登录态才能获取视频下载链接。请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，然后从浏览器 DevTools → Application → Cookies 提取 cookie。', '{}', 0, 70279, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AwsX4oHSu3', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AwsX4oHSu3', b'1', '视频号', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (13, NULL, NULL, '2026-06-30 06:27:24.503475', NULL, '{\"combined\": {\"url\": \"https://finder.video.qq.com/251/20302/stodownload?encfilekey=Cvvj5Ix3eewQsFvYyicia1J0G8R3WA7MUan24AYA8Hoj3MG9XEQprF56UnicvkDrI2nnNClub7B9wziaqtZGm8EjMHw258gTh9Qibw08t3z7o8zwotic13FTnIqA&hy=SH&idx=1&m=e544685f72bcb6ca43a9effd3de91b29&uzid=7a166&token=Cvvj5Ix3eewIL2QHboXicE2yE6XBhSvsWAxCkFjTfJUJp745kygaWOC5z0SGNsickkuL3qXHBt7iaZ1ReddRUrA3g8vWOaorWCANomGDrtZQANJzPdSZHzlv4nsca7GdficNyKzjBAQmh3l7XpaHSENJjs74j8SWRmUXBhGvlNAjBkXbdhlDQsOtjiaQptib6CXLEiaLSvrbp8WL8GmQSfTBK0vpwLCTWcPaUu6YzX3L5sP3UnfAI9VB3JjicQ&basedata=CAMSBnhXVDEyOCJaCgoKBnhXVDEyOBAACgoKBnhXVDExMxAACgoKBnhXVDEyNxAACgoKBnhXVDEyNhAACgoKBnhXVDExMhAACgoKBnhXVDExMRAACgcKA3hBMBAACgcKA3hBMhAA&sign=M-_LeoZ3g1JN-mJXiM8GQESqX30Lun5dQA5B0yDyTeivuUR2aELiNT_VmS-K6pfYsU9nn8S6IudEYRvLvcBqbA&web=1&extg=10f0000&ftype=417&svrbypass=AAuL%2FQsFAAABAAAAAACfCWk2QMKV4ya8Rl9DahAAAADnaHZTnGbFfAj9RgZXfw6VlWBeOvoxT%2FiC2D6vTXhtP3jqr4QmyjvzK2iCkm%2BaPrtq7yrnWBTiMg%3D%3D&svrnonce=1782800198&taskid=pc-1782800199768002499&fexam=1&X-snsvideoflag=xWT126&_pUid_=1782800844045-kt3pj7\", \"type\": \"combined\"}}', 0, 38, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AmZ1oWwZKX', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AmZ1oWwZKX', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (14, NULL, NULL, '2026-06-30 06:43:33.676583', NULL, '{\"combined\": {\"url\": \"https://finder.video.qq.com/251/20302/stodownload?encfilekey=Cvvj5Ix3eewK0tHtibORqcsqchXNh0Gf3sJcaYqC2rQAsbqxgcQ0KsyGC7oicic9iaN0YoTWnpHIicfO8eyynSGNXCmQf4DXUZYh3Z2JBx72wjRGOB7SbRj4ZkmmX7lQaGeJb&bizid=1023&dotrans=0&hy=SH&idx=1&m=&uzid=7a152&token=o3K9JoTic9IgRlsqibJellW0K9Ric4YBUp2s5icjXFcRmVveKPJswhGF6NFOSTMmPZIvRmvs6VnDP4YWkU4K8iblHosjwQiaDKDVpeBNibhxfRuCCz9tnqLquNzTrBrTp5E4Zq0H4IjicB0csqRriaZuCG1x41KJUwn6Jo74CCUibHdiaTgjuahK0EWAoLwNypIfvmACYIVdUqiaFuSnW4xKc8EHcxLicg2LbDbchh2CtIzyxY4icwTe0&basedata=CAMSBnhXVDEyOCJaCgoKBnhXVDEyOBAACgoKBnhXVDEyNxAACgoKBnhXVDEyNhAACgoKBnhXVDExMxAACgoKBnhXVDExMhAACgoKBnhXVDExMRAACgcKA3hBMBAACgcKA3hBMhAA&sign=BJ6wKPrKxuN27l0OdmdI_j7FC3R52AGOBj6A_kwZ_Sc6V5xp5P5HW8oaKpsmXdmXbQdG1b4A-6BzqY1e5XC8Rw&web=1&extg=10f0000&ftype=417&svrbypass=AAuL%2FQsFAAABAAAAAACMYk7pQiMFeal2N2VDahAAAADnaHZTnGbFfAj9RgZXfw6VQ%2BEz0fU4nWwqdysmOSJphg1Vew7f36nDTYpzN6KsopKsAzqY8o9yrw%3D%3D&svrnonce=1782801719&taskid=pc-1782801775393512603&fexam=1&X-snsvideoflag=xWT126&_pUid_=1782801806337-825f2x\", \"type\": \"combined\"}}', 0, 20, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/ApB3AG6s1e', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/ApB3AG6s1e', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (15, NULL, NULL, '2026-06-30 06:54:11.437070', NULL, '{\"combined\": {\"url\": \"https://finder.video.qq.com/251/20302/stodownload?encfilekey=Cvvj5Ix3eewQsFvYyicia1J3z2NQMFmUZ4RlQv4LIxjrFeOfA6T4m4XdSI5JyQS5bjtQ206S1kYIrJsawMbHsqbKNLibNcxtx7bX4c4ib0D8y8vYewyDSkfNRA&hy=SH&idx=1&m=d4dfe31f7eaae5bb51e1a88df9952922&uzid=7a1fc&token=Cvvj5Ix3eewIL2QHboXicE0Q3yL7HeXxa8cuE67h98VTO9LmLz7L39C3UCf2MksjayUytdq3gV2A6OXeTfIu1uoE3kL05NbO43Go8iaKIlu4UdMBbI3deC3icxbZvk1GvUOGv3KluQL2StQbORDCZmujEjag6joQRxI9baMRszQr1qch2RNSAToPxjykKD5QTic8ZzgmrSmWKRThYo0z9oFaBbibKAepiaAvic71EibUAkybgZl0AkPYn6qzgA&basedata=CAMSBnhXVDEyOCJaCgoKBnhXVDEyOBAACgoKBnhXVDEyNxAACgoKBnhXVDEyNhAACgoKBnhXVDExMxAACgoKBnhXVDExMhAACgoKBnhXVDExMRAACgcKA3hBMBAACgcKA3hBMhAA&sign=A_mcEYhIRlIVnTRTnFcKI-9NbLQhbQpmaJF9dLF72VbeFFZse04kFRpyPEIToWTjb97hVGnRFTacJ40_ZcRj6g&web=1&extg=10f0000&ftype=417&svrbypass=AAuL%2FQsFAAABAAAAAADXDyj4wl1BMitDN2VDahAAAADnaHZTnGbFfAj9RgZXfw6VQ%2BEz0fU4hGwqFBZ6Ehtphg1Vew7f36nDy4Et0wmUH5tb0ij5ym%2BEiw%3D%3D&svrnonce=1782801719&taskid=pc-1782801775393111964&fexam=1&X-snsvideoflag=xWT126&_pUid_=1782802450945-kmxcnw\", \"type\": \"combined\"}}', 0, 588, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AeXNoRLJmW', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AeXNoRLJmW', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (16, NULL, NULL, '2026-06-30 07:00:29.740730', NULL, '{\"combined\": {\"url\": \"https://finder.video.qq.com/251/20302/stodownload?encfilekey=rgjNqbibdAo1OEsicY82HV0566OdhOR6tuUXJNlXTkPnM6u3dHHLsPazmTDvUBQDgQGFMeibTnAPqOxcAjhtpystg&bizid=1023&dotrans=0&hy=SH&idx=1&m=&uzid=7a1b6&token=Cvvj5Ix3eewIL2QHboXicE0Q3yL7HeXxavDPgdVgYqadiazNgVbqQBT98N1kKOCBKaspJsiaDhdqdP6RwPZ1qGhIkXLAMDOXnr79d0xCPyMibK1vyVSgHWpT73icY3Go5GfvHsllU7c0BPJWKW13zysGwBOvb3TFEJCnSyHtFiaVTibJb8ekZUXkQp6kRNY2ia5gIxwGFQ8L2yIDF0F7JoFicDRlaibducj0ia3x4gv9r79SvydsMEAibWib3uBHzag&basedata=CAMSBnhXVDEyOCJaCgoKBnhXVDEyOBAACgoKBnhXVDEyNxAACgoKBnhXVDExMxAACgoKBnhXVDEyNhAACgoKBnhXVDExMhAACgoKBnhXVDExMRAACgcKA3hBMBAACgcKA3hBMhAA&sign=QGQSbUiVoDJgK-c0RnopYFTXaa3_h3T_H7LDPOJKBNmTmYI9UjMmTCh5smWxILBFBSlXzYgTpPc_3qoWKi-ZNQ&web=1&extg=10f0000&ftype=417&svrbypass=AAuL%2FQsFAAABAAAAAACJbmqtsUdxp%2F6XN2VDahAAAADnaHZTnGbFfAj9RgZXfw6VQ%2BEz0fU4v2oiZCE3CHpphg1Vew7f36nDhuti1HoOYb68EoEZxLRtbg%3D%3D&svrnonce=1782801719&taskid=pc-1782801775394780094&fexam=1&X-snsvideoflag=xWT126&_pUid_=1782802822396-z76ppv\", \"type\": \"combined\"}}', 0, 1033, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AdU3xg7sxS', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AdU3xg7sxS', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (17, NULL, NULL, '2026-06-30 07:06:22.439928', '[未登录] 需要配置微信登录态才能获取视频下载链接。请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，然后从浏览器 DevTools → Application → Cookies 提取 cookie。', '{}', 0, 69849, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AS9Sz1k3U7', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AS9Sz1k3U7', b'1', '视频号', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (18, NULL, NULL, '2026-06-30 07:10:26.974286', NULL, '{\"combined\": {\"url\": \"http://127.0.0.1:9600/static/videos/43.mp4\", \"type\": \"combined\"}}', 0, 12865, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AwqA94XnnP', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AwqA94XnnP', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (19, NULL, NULL, '2026-06-30 07:37:36.451285', NULL, '{\"combined\": {\"url\": \"http://127.0.0.1:9600/static/videos/51.mp4\", \"type\": \"combined\"}}', 0, 20949, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AziyaAH1II', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AziyaAH1II', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (20, NULL, NULL, '2026-06-30 07:44:20.464764', NULL, '{\"combined\": {\"url\": \"http://127.0.0.1:9600/static/videos/39.mp4\", \"type\": \"combined\"}}', 0, 18659, NULL, 0, '0:0:0:0:0:0:0:1', 'https://weixin.qq.com/sph/AwUBhXobou', NULL, 'weixin', 'video', '', NULL, 'https://weixin.qq.com/sph/AwUBhXobou', b'1', '未知标题', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (21, NULL, NULL, '2026-06-30 08:54:16.988609', '第一集：师父该入万魂幡了 #原创动画 #二次元 #ai #ai动画 - 阿白于20260518发布在抖音，已经收获了104.7万个喜欢，来抖音，记录美好生活！', '{\"video\": {\"url\": \"https://v11-web.douyinvod.com/87cc03f781dc708f492d2305c0ba9618/6a44d671/video/tos/cn/tos-cn-vd-0026/o8AtFrFjDAAVE84LAHFADM9Z4BfmqAAREfgtAC/media-video-avc1/?a=6383&br=1280&bt=1280&btag=80000e00028000&cd=0%7C0%7C0%7C3&ch=0&cquery=100w_100o&cr=8&cs=0&cv=1&dr=0&ds=3&dy_q=1782809649&er=1&l=20260630165409C8E3BC3E7C7A726A050A&lr=default&mime_type=video_mp4&qs=1&rc=ZjZnOzRnNGhlNjk4OzY4NkBpM3Z0d3Y5cnBlOzMzNGkzM0AtMjFeNWIvNTAxYzMuYmBgYSMuNGo1MmRjMjJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"video\", \"quality\": \"1.3 Mbps\"}, \"combined\": {\"url\": \"https://v11-web.douyinvod.com/c21d7ed344694093ac6fa78b255bc059/6a43af1b/video/tos/cn/tos-cn-ve-15/ogaezwAFeAgwpWYKBG7UboCICIBGLB6PHWeRPx/?a=6383&br=1340&bt=1340&btag=c0000e00028000&cd=0%7C0%7C0%7C3&ch=26&cquery=100B_100H_100K_100o_100w&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782809643&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=iXM36qnmoss1CG15g3NQjViZn37bKQJEWpmXdug3m09NTAQ9H6KM&l=2026063016540349DCCE788274919C3689&lr=all&mime_type=video_mp4&qs=1&rc=NzM4OTZmaGVmOGZnZjZkZ0BpM3Z0d3Y5cnBlOzMzNGkzM0AtYy4tNV9fNTMxYWNgX141YSMuNGo1MmRjMjJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"1.3 Mbps\"}}', 0, 17745, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/VIXGpW5Nwds/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/VIXGpW5Nwds/', b'1', '第一集：师父该入万魂幡了 #原创动画 #二次元 #ai #ai动画', NULL, NULL, 0);
INSERT INTO `video_record` VALUES (22, NULL, NULL, '2026-06-30 08:55:16.771281', '第一集：师父该入万魂幡了 #原创动画 #二次元 #ai #ai动画 - 阿白于20260518发布在抖音，已经收获了104.7万个喜欢，来抖音，记录美好生活！', '{\"combined\": {\"url\": \"https://v11-weba.douyinvod.com/8cd7e0caac698ca5bcdb445285684ec8/6a43af5c/video/tos/cn/tos-cn-ve-15/ogaezwAFeAgwpWYKBG7UboCICIBGLB6PHWeRPx/?a=6383&br=1340&bt=1340&btag=c0000e00028000&cd=0%7C0%7C0%7C3&ch=26&cquery=100H_100K_100o_100w_100B&cr=3&cs=0&cv=1&dr=0&ds=3&dy_q=1782809708&feature_id=37f92ebd2877ae8e7eba995d406c5150&ft=GZnU0RqeffPdXP~ka1jNvAq-antLjrKbt8puRka8mV1zljVhWL6&l=20260630165508CB0D32BF7FA15D527A32&lr=all&mime_type=video_mp4&qs=1&rc=NzM4OTZmaGVmOGZnZjZkZ0BpM3Z0d3Y5cnBlOzMzNGkzM0AtYy4tNV9fNTMxYWNgX141YSMuNGo1MmRjMjJhLS1kLTBzcw%3D%3D&temp=1\", \"type\": \"combined\", \"quality\": \"1.3 Mbps\"}}', 0, 17560, NULL, 0, '0:0:0:0:0:0:0:1', 'https://v.douyin.com/VIXGpW5Nwds/', NULL, 'douyin', NULL, '', NULL, 'https://v.douyin.com/VIXGpW5Nwds/', b'1', '第一集：师父该入万魂幡了 #原创动画 #二次元 #ai #ai动画', NULL, NULL, 0);

-- ----------------------------
-- Table structure for weixin_cookie
-- ----------------------------
DROP TABLE IF EXISTS `weixin_cookie`;
CREATE TABLE `weixin_cookie`  (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `batch_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `cookie_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `cookie_value` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `domain` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `expires` bigint NULL DEFAULT NULL,
  `http_only` bit(1) NULL DEFAULT NULL,
  `path` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `same_site` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `secure` bit(1) NULL DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_cookie_name`(`cookie_name` ASC) USING BTREE,
  INDEX `idx_batch_id`(`batch_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of weixin_cookie
-- ----------------------------

SET FOREIGN_KEY_CHECKS = 1;
