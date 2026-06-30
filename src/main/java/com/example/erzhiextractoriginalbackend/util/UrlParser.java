package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UrlParser {

    private static final Pattern URL_PATTERN = Pattern.compile(
            "https?://[^\\s<>\"{}|\\\\^`\\[\\]]+",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Extract the first URL from text (e.g., share copy-paste text).
     */
    public static String extractFirstUrl(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = URL_PATTERN.matcher(text);
        if (m.find()) {
            String url = trimTrailingPunctuation(m.group());
            return url;
        }
        return null;
    }

    /**
     * Check if text looks like a share text (contains URL + share-related keywords).
     */
    public static boolean isShareText(String text) {
        if (text == null || text.isEmpty()) return false;
        String lower = text.toLowerCase();
        return (lower.contains("http://") || lower.contains("https://"))
                && (lower.contains("分享") || lower.contains("复制") || lower.contains("打开")
                || lower.contains("口令") || lower.contains("share"));
    }

    private static String trimTrailingPunctuation(String url) {
        if (url == null) return null;
        return url.replaceAll("[.,;:!?，。；：！？、）()》>\"'\\\\]+$", "");
    }
}
