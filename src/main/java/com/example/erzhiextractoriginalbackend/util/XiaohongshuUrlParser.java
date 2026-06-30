package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class XiaohongshuUrlParser {

    private static final Pattern NOTE_ID_PATTERN = Pattern.compile("[a-f0-9]{24}", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_PATTERN = Pattern.compile(
            "https?://(?:www\\.)?xiaohongshu\\.com/(?:explore|discovery/item)/([a-f0-9]{24})",
            Pattern.CASE_INSENSITIVE
    );

    public static boolean isValidXiaohongshuUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String host = PlatformUtils.extractHostname(url);
        if (host == null) return false;
        if (!host.contains("xiaohongshu.com") && !host.contains("xhslink.com")) return false;

        if (host.contains("xhslink.com")) return true;

        Matcher m = URL_PATTERN.matcher(url);
        return m.find();
    }

    public static String extractNoteId(String url) {
        if (url == null) return null;
        Matcher m = NOTE_ID_PATTERN.matcher(url);
        if (m.find()) return m.group();
        return null;
    }

    public static String normalizeXiaohongshuUrl(String url) {
        if (url == null) return null;
        String noteId = extractNoteId(url);
        if (noteId == null) return url;

        // Build normalized URL with preserved security tokens
        String base = "https://www.xiaohongshu.com/discovery/item/" + noteId;
        StringBuilder params = new StringBuilder();
        String[] keepParams = {"xsec_token", "xsec_source", "share_id"};
        for (String key : keepParams) {
            String val = extractQueryParam(url, key);
            if (val != null) {
                if (params.length() > 0) params.append("&");
                params.append(key).append("=").append(val);
            }
        }
        return params.length() > 0 ? base + "?" + params : base;
    }

    public static String extractXiaohongshuUrlFromText(String text) {
        return UrlParser.extractFirstUrl(text);
    }

    private static String extractQueryParam(String url, String key) {
        if (url == null || !url.contains("?")) return null;
        String query = url.substring(url.indexOf("?") + 1);
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && kv[0].equalsIgnoreCase(key)) {
                return kv[1];
            }
        }
        return null;
    }
}
