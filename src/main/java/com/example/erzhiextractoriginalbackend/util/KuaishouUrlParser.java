package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Pattern;

public class KuaishouUrlParser {

    private static final Pattern VALID_PATH_PATTERN = Pattern.compile(
            "/(short-video|photo|fw/photo|f|profile)/"
    );

    public static boolean isValidKuaishouUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String host = PlatformUtils.extractHostname(url);
        if (host == null) return false;
        if (!host.contains("kuaishou.com")) return false;

        // v.kuaishou.com short links are always valid
        if (host.equals("v.kuaishou.com")) return true;

        String path = extractPath(url);
        return path != null && VALID_PATH_PATTERN.matcher(path).find();
    }

    public static String normalizeKuaishouUrl(String url) {
        return url; // Keep as-is for short links and share text
    }

    public static String extractKuaishouUrlFromText(String text) {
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
