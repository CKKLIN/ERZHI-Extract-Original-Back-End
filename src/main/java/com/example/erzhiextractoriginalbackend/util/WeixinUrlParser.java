package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WeixinUrlParser {

    private static final Pattern FEED_ID_PATTERN = Pattern.compile(
            "(?:feed/|feedId=|feedid=|objectId=|id=)([a-zA-Z0-9_-]+)",
            Pattern.CASE_INSENSITIVE
    );

    public static boolean isValidWeixinUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String host = PlatformUtils.extractHostname(url);
        if (host == null) return false;
        return host.contains("channels.weixin.qq.com")
                || host.contains("finder.video.qq.com")
                || host.contains("weixin.qq.com")
                || host.contains("s.weixin.qq.com");
    }

    public static String extractFeedId(String url) {
        if (url == null) return null;
        Matcher m = FEED_ID_PATTERN.matcher(url);
        return m.find() ? m.group(1) : null;
    }

    public static String normalizeWeixinUrl(String url) {
        if (url == null) return null;

        // For short/redirect domains, keep as-is
        String host = PlatformUtils.extractHostname(url);
        if (host != null && (host.contains("weixin.qq.com") || host.contains("s.weixin.qq.com")
                || host.contains("finder.video.qq.com"))) {
            return url;
        }

        // For channels.weixin.qq.com, clean query params
        try {
            String base = url.split("\\?")[0];
            StringBuilder params = new StringBuilder();
            String[] keepParams = {"feedId", "id", "token", "objectId", "nonceId", "shareId"};
            for (String key : keepParams) {
                String val = extractQueryParam(url, key);
                if (val != null) {
                    if (params.length() > 0) params.append("&");
                    params.append(key).append("=").append(val);
                }
            }
            return params.length() > 0 ? base + "?" + params : base;
        } catch (Exception e) {
            return url;
        }
    }

    public static String extractWeixinUrlFromText(String text) {
        return UrlParser.extractFirstUrl(text);
    }

    private static String extractQueryParam(String url, String key) {
        if (url == null || !url.contains("?")) return null;
        String query = url.substring(url.indexOf("?") + 1);
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && kv[0].equalsIgnoreCase(key)) return kv[1];
        }
        return null;
    }
}
