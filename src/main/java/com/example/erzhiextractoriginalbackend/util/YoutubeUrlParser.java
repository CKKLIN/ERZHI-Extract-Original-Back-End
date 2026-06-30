package com.example.erzhiextractoriginalbackend.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class YoutubeUrlParser {

    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("[a-zA-Z0-9_-]{11}");

    public static boolean isValidYouTubeUrl(String url) {
        return extractYouTubeVideoId(url) != null;
    }

    public static String extractYouTubeVideoId(String url) {
        if (url == null || url.isEmpty()) return null;

        // youtu.be/{id} or youtube.com/shorts/{id} or youtube.com/embed/{id} or youtube.com/live/{id}
        Pattern shortPattern = Pattern.compile(
                "(?:youtu\\.be|youtube\\.com/(?:shorts|embed|live))/([a-zA-Z0-9_-]{11})"
        );
        Matcher m = shortPattern.matcher(url);
        if (m.find()) {
            String id = m.group(1);
            if (VIDEO_ID_PATTERN.matcher(id).matches()) return id;
        }

        // youtube.com/watch?v={id}
        String v = extractQueryParam(url, "v");
        if (v != null && VIDEO_ID_PATTERN.matcher(v).matches()) return v;

        return null;
    }

    public static String normalizeYouTubeUrl(String url) {
        String videoId = extractYouTubeVideoId(url);
        return videoId != null ? "https://www.youtube.com/watch?v=" + videoId : url;
    }

    public static String extractYouTubeUrlFromText(String text) {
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
