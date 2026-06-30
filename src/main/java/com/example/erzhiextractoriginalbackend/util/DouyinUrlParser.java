package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Pattern;

public class DouyinUrlParser {

    private static final Pattern VALID_PATH_PATTERN = Pattern.compile(
            "/(video|note|share/video|share/note|user|jingxuan)/"
    );

    private static final Pattern SHARE_TEXT_URL_PATTERN = Pattern.compile(
            "https?://v\\.douyin\\.com/[A-Za-z0-9]+/?",
            Pattern.CASE_INSENSITIVE
    );

    public static boolean isValidDouyinUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String host = PlatformUtils.extractHostname(url);
        if (host == null) return false;

        if (!host.contains("douyin.com") && !host.contains("iesdouyin.com")) {
            return false;
        }

        // For shared short links, be permissive
        if (host.equals("v.douyin.com")) return true;

        // Check path patterns
        String path = extractPath(url);
        if (path != null && VALID_PATH_PATTERN.matcher(path).find()) return true;

        return false;
    }

    public static String normalizeUrl(String url) {
        if (url == null) return null;
        try {
            // Keep only essential query params: modal_id, video_id, item_id
            String baseUrl = url.split("\\?")[0];
            String query = url.contains("?") ? url.substring(url.indexOf("?") + 1) : "";
            StringBuilder keepParams = new StringBuilder();
            for (String param : query.split("&")) {
                String key = param.split("=")[0].toLowerCase();
                if (key.equals("modal_id") || key.equals("video_id") || key.equals("item_id")) {
                    if (keepParams.length() > 0) keepParams.append("&");
                    keepParams.append(param);
                }
            }
            return keepParams.length() > 0 ? baseUrl + "?" + keepParams : baseUrl;
        } catch (Exception e) {
            return url;
        }
    }

    public static String extractUrlFromText(String text) {
        if (text == null || text.isEmpty()) return null;
        java.util.regex.Matcher m = SHARE_TEXT_URL_PATTERN.matcher(text);
        if (m.find()) return m.group();
        // Fallback: extract any douyin URL from text
        return UrlParser.extractFirstUrl(text);
    }

    private static String extractPath(String url) {
        try {
            String withoutProtocol = url.replaceFirst("^https?://[^/]+", "");
            int q = withoutProtocol.indexOf('?');
            return q > 0 ? withoutProtocol.substring(0, q) : withoutProtocol;
        } catch (Exception e) {
            return null;
        }
    }
}
