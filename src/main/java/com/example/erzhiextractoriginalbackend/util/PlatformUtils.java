package com.example.erzhiextractoriginalbackend.util;

import com.example.erzhiextractoriginalbackend.model.enums.Platform;

public class PlatformUtils {

    /**
     * Detect platform from URL by matching domain names.
     */
    public static Platform detectPlatform(String url) {
        if (url == null || url.isEmpty()) return null;
        String host = extractHostname(url);
        if (host == null) return null;

        // Douyin
        if (host.contains("douyin.com") || host.contains("iesdouyin.com")) {
            return Platform.DOUYIN;
        }
        // Xiaohongshu
        if (host.contains("xiaohongshu.com") || host.contains("xhslink.com")) {
            return Platform.XIAOHONGSHU;
        }
        // Bilibili
        if (host.contains("bilibili.com") || host.contains("b23.tv")) {
            return Platform.BILIBILI;
        }
        // Kuaishou
        if (host.contains("kuaishou.com")) {
            return Platform.KUAISHOU;
        }
        // YouTube
        if (host.contains("youtube.com") || host.contains("youtu.be")) {
            return Platform.YOUTUBE;
        }
        // Weixin (视频号)
        // channels.weixin.qq.com / finder.video.qq.com / s.weixin.qq.com
        // Short URLs: weixin.qq.com/sph/xxx, weixin.qq.com/s/xxx
        if (host.contains("channels.weixin.qq.com")
                || host.contains("finder.video.qq.com")
                || host.contains("s.weixin.qq.com")
                || (host.contains("weixin.qq.com") && (url.contains("sph")
                    || url.contains("channels") || url.contains("finder")
                    || url.contains("video")))) {
            return Platform.WEIXIN;
        }
        return null;
    }

    /**
     * Get platform Referer URL for bypassing CDN checks.
     */
    public static String getPlatformReferer(Platform platform) {
        if (platform == null) return "https://www.douyin.com/";
        return platform.getReferer();
    }

    /**
     * Determine Referer based on CDN URL domain.
     */
    public static String getRefererByCdnUrl(String cdnUrl) {
        if (cdnUrl == null) return "https://www.douyin.com/";
        String host = extractHostname(cdnUrl);
        if (host == null) return "https://www.douyin.com/";

        if (host.contains("douyin") || host.contains("iesdouyin") || host.contains("bytecdn")) {
            return "https://www.douyin.com/";
        }
        if (host.contains("xhscdn") || host.contains("xiaohongshu") || host.contains("xhslink")) {
            return "https://www.xiaohongshu.com/";
        }
        if (host.contains("bilivideo") || host.contains("bilibili") || host.contains("hdslb")) {
            return "https://www.bilibili.com/";
        }
        if (host.contains("kuaishou") || host.contains("ksv") || host.contains("txmov2")) {
            return "https://www.kuaishou.com/";
        }
        if (host.contains("youtube") || host.contains("ytimg") || host.contains("googlevideo")) {
            return "https://www.youtube.com/";
        }
        if (host.contains("finder.video.qq") || host.contains("sns.video.qq")
                || host.contains("wxapp.tc.qq") || host.contains("szdownload.weixin")) {
            return "https://channels.weixin.qq.com/";
        }
        return "https://www.douyin.com/";
    }

    public static String extractHostname(String url) {
        try {
            String host = url.replaceFirst("^https?://", "");
            int slash = host.indexOf('/');
            if (slash > 0) host = host.substring(0, slash);
            int colon = host.indexOf(':');
            if (colon > 0) host = host.substring(0, colon);
            return host.toLowerCase();
        } catch (Exception e) {
            return null;
        }
    }
}
