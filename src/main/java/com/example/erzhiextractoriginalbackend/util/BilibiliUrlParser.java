package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BilibiliUrlParser {

    private static final Pattern BV_PATTERN = Pattern.compile("BV[a-zA-Z0-9]{10}");
    private static final Pattern AV_PATTERN = Pattern.compile("av(\\d+)", Pattern.CASE_INSENSITIVE);

    public static boolean isValidBilibiliUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String host = PlatformUtils.extractHostname(url);
        if (host == null) return false;
        if (!host.contains("bilibili.com") && !host.contains("b23.tv")) return false;
        if (host.contains("b23.tv")) return true;
        return extractBvid(url) != null || extractAid(url) != null;
    }

    public static String extractBvid(String url) {
        if (url == null) return null;
        Matcher m = BV_PATTERN.matcher(url);
        return m.find() ? m.group() : null;
    }

    public static String extractAid(String url) {
        if (url == null) return null;
        Matcher m = AV_PATTERN.matcher(url);
        return m.find() ? "av" + m.group(1) : null;
    }

    public static String extractVideoId(String url) {
        String bvid = extractBvid(url);
        if (bvid != null) return bvid;
        return extractAid(url);
    }

    public static String normalizeBilibiliUrl(String url) {
        String bvid = extractBvid(url);
        if (bvid != null) {
            String base = "https://www.bilibili.com/video/" + bvid;
            String p = extractQueryParam(url, "p");
            return p != null ? base + "?p=" + p : base;
        }
        return url;
    }

    public static String extractBilibiliUrlFromText(String text) {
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
