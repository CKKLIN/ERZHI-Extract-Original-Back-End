package com.example.erzhiextractoriginalbackend.model.enums;

import lombok.Getter;

@Getter
public enum Platform {
    DOUYIN("douyin", "抖音", "https://www.douyin.com/"),
    XIAOHONGSHU("xiaohongshu", "小红书", "https://www.xiaohongshu.com/"),
    BILIBILI("bilibili", "B站", "https://www.bilibili.com/"),
    KUAISHOU("kuaishou", "快手", "https://www.kuaishou.com/"),
    YOUTUBE("youtube", "YouTube", "https://www.youtube.com/"),
    WEIXIN("weixin", "微信视频号", "https://channels.weixin.qq.com/");

    private final String key;
    private final String name;
    private final String referer;

    Platform(String key, String name, String referer) {
        this.key = key;
        this.name = name;
        this.referer = referer;
    }

    public static Platform fromKey(String key) {
        for (Platform p : values()) {
            if (p.key.equals(key)) return p;
        }
        return null;
    }
}
