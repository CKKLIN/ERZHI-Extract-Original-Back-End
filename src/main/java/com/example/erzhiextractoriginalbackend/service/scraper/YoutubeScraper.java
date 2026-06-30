package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks.DownloadLink;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse.Author;
import com.example.erzhiextractoriginalbackend.util.YoutubeUrlParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class YoutubeScraper implements ScraperStrategy {

    private static final Logger log = LoggerFactory.getLogger(YoutubeScraper.class);

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final String DEFAULT_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8";
    private static final String DEFAULT_CLIENT_VERSION = "2.20250617.00.00";

    // Combined format itag map
    private static final Map<Integer, QualityInfo> ITAG_MAP = new LinkedHashMap<>();

    private static class QualityInfo {
        final String type;
        final String label;
        final int priority;

        QualityInfo(String type, String label, int priority) {
            this.type = type;
            this.label = label;
            this.priority = priority;
        }
    }

    static {
        // Combined (video+audio)
        ITAG_MAP.put(22, new QualityInfo("combined", "720p", 20));
        ITAG_MAP.put(18, new QualityInfo("combined", "360p", 10));

        // Video only (DASH)
        ITAG_MAP.put(313, new QualityInfo("video", "2160p", 100));
        ITAG_MAP.put(271, new QualityInfo("video", "1440p", 90));
        ITAG_MAP.put(303, new QualityInfo("video", "1080p 60fps", 80));
        ITAG_MAP.put(299, new QualityInfo("video", "1080p HFR", 75));
        ITAG_MAP.put(137, new QualityInfo("video", "1080p", 70));
        ITAG_MAP.put(298, new QualityInfo("video", "720p HFR", 65));
        ITAG_MAP.put(302, new QualityInfo("video", "720p 60fps", 60));
        ITAG_MAP.put(136, new QualityInfo("video", "720p", 50));
        ITAG_MAP.put(135, new QualityInfo("video", "480p", 40));
        ITAG_MAP.put(134, new QualityInfo("video", "360p", 30));
        ITAG_MAP.put(133, new QualityInfo("video", "240p", 20));

        // Audio only (DASH)
        ITAG_MAP.put(251, new QualityInfo("audio", "Opus 160kbps", 40));
        ITAG_MAP.put(140, new QualityInfo("audio", "AAC 128kbps", 30));
        ITAG_MAP.put(250, new QualityInfo("audio", "Opus 70kbps", 20));
        ITAG_MAP.put(249, new QualityInfo("audio", "Opus 50kbps", 10));
    }

    @Autowired
    private WebClient webClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean supports(String url) {
        return YoutubeUrlParser.isValidYouTubeUrl(url);
    }

    @Override
    public boolean needsBrowser() {
        return false;
    }

    @Override
    public VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException {
        // Extract video ID
        String videoId = YoutubeUrlParser.extractYouTubeVideoId(url);
        if (videoId == null) {
            throw new IOException("无法提取 YouTube 视频 ID");
        }

        log.info("YouTube 视频 ID: {}", videoId);

        try {
            // 1. Fetch API config (key + client version)
            ApiConfig apiConfig = fetchApiConfig();

            // 2. Call innertube API
            JsonNode response = callInnertubeApi(videoId, apiConfig.apiKey, apiConfig.clientVersion);

            if (response == null) {
                throw new IOException("YouTube API 请求失败，请稍后重试");
            }

            // Check playability status
            JsonNode playabilityStatus = response.get("playabilityStatus");
            if (playabilityStatus != null) {
                String status = getStringField(playabilityStatus, "status");
                if ("ERROR".equals(status) || "LOGIN_REQUIRED".equals(status)) {
                    String reason = getStringField(playabilityStatus, "reason");
                    if (reason.isEmpty()) reason = "该视频无法播放";
                    throw new IOException(reason);
                }
            }

            // 3. Extract video details
            JsonNode videoDetails = response.get("videoDetails");
            JsonNode streamingData = response.get("streamingData");

            String title = videoDetails != null ? getStringField(videoDetails, "title") : "未知标题";
            if (title.isEmpty()) title = "未知标题";

            int duration = 0;
            if (videoDetails != null && videoDetails.has("lengthSeconds")) {
                try {
                    duration = Integer.parseInt(videoDetails.get("lengthSeconds").asText());
                } catch (NumberFormatException e) {
                    duration = 0;
                }
            }

            // Author
            String authorName = null;
            String authorAvatar = null;
            if (videoDetails != null) {
                authorName = getStringField(videoDetails, "author");
                String channelId = getStringField(videoDetails, "channelId");
                if (!channelId.isEmpty()) {
                    authorAvatar = "https://yt3.ggpht.com/ytc/" + channelId + "=s176-c-k-c0x00ffffff-no-rj";
                }
            }
            Author author = authorName != null && !authorName.isEmpty()
                    ? Author.builder().name(authorName).avatar(authorAvatar != null ? authorAvatar : "").build()
                    : null;

            // Thumbnail
            String poster = "https://i.ytimg.com/vi/" + videoId + "/maxresdefault.jpg";
            if (videoDetails != null && videoDetails.has("thumbnail")) {
                JsonNode thumbnails = videoDetails.get("thumbnail").get("thumbnails");
                if (thumbnails != null && thumbnails.isArray() && thumbnails.size() > 0) {
                    JsonNode lastThumb = thumbnails.get(thumbnails.size() - 1);
                    if (lastThumb.has("url")) {
                        poster = lastThumb.get("url").asText();
                    }
                }
            }

            // Description
            String description = videoDetails != null ? getStringField(videoDetails, "shortDescription") : "";
            if (description.length() > 500) {
                description = description.substring(0, 500);
            }

            // 4. Pick best download links
            DownloadLinks downloadLinks = pickBestFormats(streamingData);

            log.info("YouTube 成功: {}", title.length() > 40 ? title.substring(0, 40) : title);

            return VideoInfoResponse.builder()
                    .title(title)
                    .url("https://www.youtube.com/watch?v=" + videoId)
                    .description(description)
                    .poster(poster)
                    .duration(duration)
                    .width(1920)
                    .height(1080)
                    .downloadLinks(downloadLinks)
                    .platform("youtube")
                    .postType("video")
                    .author(author)
                    .build();

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log.error("YouTube 爬取异常: {}", e.getMessage(), e);
            throw new IOException("解析失败，请稍后重试", e);
        }
    }

    /**
     * Fetch YouTube homepage HTML to extract INNERTUBE_API_KEY and INNERTUBE_CLIENT_VERSION.
     */
    private ApiConfig fetchApiConfig() {
        try {
            String html = webClient.get()
                    .uri("https://www.youtube.com/")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(10));

            if (html != null) {
                Pattern apiKeyPattern = Pattern.compile("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"");
                Pattern clientVersionPattern = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"");
                Pattern altKeyPattern = Pattern.compile("\"innertubeApiKey\"\\s*:\\s*\"([^\"]+)\"");

                Matcher apiKeyMatcher = apiKeyPattern.matcher(html);
                Matcher clientVersionMatcher = clientVersionPattern.matcher(html);
                Matcher altKeyMatcher = altKeyPattern.matcher(html);

                String apiKey = DEFAULT_API_KEY;
                String clientVersion = DEFAULT_CLIENT_VERSION;

                if (apiKeyMatcher.find()) {
                    apiKey = apiKeyMatcher.group(1);
                } else if (altKeyMatcher.find()) {
                    apiKey = altKeyMatcher.group(1);
                }

                if (clientVersionMatcher.find()) {
                    clientVersion = clientVersionMatcher.group(1);
                }

                log.info("API key: {}...", apiKey.length() > 20 ? apiKey.substring(0, 20) : apiKey);
                return new ApiConfig(apiKey, clientVersion);
            }
        } catch (Exception e) {
            log.warn("获取首页失败: {}, 使用默认配置", e.getMessage());
        }
        return new ApiConfig(DEFAULT_API_KEY, DEFAULT_CLIENT_VERSION);
    }

    /**
     * Call the YouTube innertube API to get video player data.
     */
    private JsonNode callInnertubeApi(String videoId, String apiKey, String clientVersion) {
        try {
            String apiUrl = "https://www.youtube.com/youtubei/v1/player?key=" + apiKey;

            // Build request body
            Map<String, Object> requestBody = new LinkedHashMap<>();
            Map<String, Object> context = new LinkedHashMap<>();
            Map<String, Object> client = new LinkedHashMap<>();
            client.put("clientName", "WEB");
            client.put("clientVersion", clientVersion);
            client.put("hl", "zh-CN");
            client.put("gl", "CN");
            context.put("client", client);
            requestBody.put("context", context);
            requestBody.put("videoId", videoId);

            String responseStr = webClient.post()
                    .uri(apiUrl)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .header("Origin", "https://www.youtube.com")
                    .header("Referer", "https://www.youtube.com/watch?v=" + videoId)
                    .bodyValue(requestBody)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(15));

            if (responseStr == null || responseStr.isEmpty()) {
                return null;
            }

            JsonNode json = objectMapper.readTree(responseStr);

            // Check for API error
            if (json.has("error") && !json.get("error").isNull()) {
                log.warn("API 返回错误: {}", json.get("error").toString());
                return null;
            }

            return json;
        } catch (Exception e) {
            log.warn("API 请求失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Pick the best combined, video-only, and audio-only formats from streamingData.
     */
    private DownloadLinks pickBestFormats(JsonNode streamingData) {
        DownloadLink combined = null;
        DownloadLink video = null;
        DownloadLink audio = null;

        if (streamingData == null) {
            return DownloadLinks.builder().build();
        }

        // Combined formats
        if (streamingData.has("formats") && streamingData.get("formats").isArray()) {
            List<JsonNode> combinedFormats = new ArrayList<>();
            for (JsonNode fmt : streamingData.get("formats")) {
                int itag = fmt.has("itag") ? fmt.get("itag").asInt() : 0;
                QualityInfo info = ITAG_MAP.get(itag);
                if (info != null && "combined".equals(info.type)) {
                    combinedFormats.add(fmt);
                }
            }

            if (!combinedFormats.isEmpty()) {
                combinedFormats.sort((a, b) -> {
                    int itagA = a.has("itag") ? a.get("itag").asInt() : 0;
                    int itagB = b.has("itag") ? b.get("itag").asInt() : 0;
                    QualityInfo infoA = ITAG_MAP.get(itagA);
                    QualityInfo infoB = ITAG_MAP.get(itagB);
                    int pA = infoA != null ? infoA.priority : 0;
                    int pB = infoB != null ? infoB.priority : 0;
                    return Integer.compare(pB, pA);
                });

                JsonNode best = combinedFormats.get(0);
                int itag = best.has("itag") ? best.get("itag").asInt() : 0;
                QualityInfo info = ITAG_MAP.get(itag);
                combined = DownloadLink.builder()
                        .url(getStringField(best, "url"))
                        .type("combined")
                        .quality(info != null ? info.label : "unknown")
                        .build();
            }
        }

        // Adaptive formats (video and audio DASH)
        if (streamingData.has("adaptiveFormats") && streamingData.get("adaptiveFormats").isArray()) {
            List<JsonNode> videoFormats = new ArrayList<>();
            List<JsonNode> audioFormats = new ArrayList<>();

            for (JsonNode fmt : streamingData.get("adaptiveFormats")) {
                int itag = fmt.has("itag") ? fmt.get("itag").asInt() : 0;
                QualityInfo info = ITAG_MAP.get(itag);
                if (info == null) continue;

                String mimeType = getStringField(fmt, "mimeType");

                if ("video".equals(info.type) && mimeType.startsWith("video")) {
                    videoFormats.add(fmt);
                } else if ("audio".equals(info.type) && mimeType.startsWith("audio")) {
                    audioFormats.add(fmt);
                }
            }

            // Best video
            if (!videoFormats.isEmpty()) {
                videoFormats.sort((a, b) -> {
                    int itagA = a.has("itag") ? a.get("itag").asInt() : 0;
                    int itagB = b.has("itag") ? b.get("itag").asInt() : 0;
                    QualityInfo infoA = ITAG_MAP.get(itagA);
                    QualityInfo infoB = ITAG_MAP.get(itagB);
                    int pA = infoA != null ? infoA.priority : 0;
                    int pB = infoB != null ? infoB.priority : 0;
                    return Integer.compare(pB, pA);
                });

                JsonNode best = videoFormats.get(0);
                int itag = best.has("itag") ? best.get("itag").asInt() : 0;
                QualityInfo info = ITAG_MAP.get(itag);
                String qualityLabel = info != null ? info.label : "unknown";
                String qualityLabelRaw = getStringField(best, "qualityLabel");
                if (!qualityLabelRaw.isEmpty()) {
                    qualityLabel += " (" + qualityLabelRaw + ")";
                }
                video = DownloadLink.builder()
                        .url(getStringField(best, "url"))
                        .type("video")
                        .quality(qualityLabel)
                        .build();
            }

            // Best audio
            if (!audioFormats.isEmpty()) {
                audioFormats.sort((a, b) -> {
                    int itagA = a.has("itag") ? a.get("itag").asInt() : 0;
                    int itagB = b.has("itag") ? b.get("itag").asInt() : 0;
                    QualityInfo infoA = ITAG_MAP.get(itagA);
                    QualityInfo infoB = ITAG_MAP.get(itagB);
                    int pA = infoA != null ? infoA.priority : 0;
                    int pB = infoB != null ? infoB.priority : 0;
                    return Integer.compare(pB, pA);
                });

                JsonNode best = audioFormats.get(0);
                int itag = best.has("itag") ? best.get("itag").asInt() : 0;
                QualityInfo info = ITAG_MAP.get(itag);
                audio = DownloadLink.builder()
                        .url(getStringField(best, "url"))
                        .type("audio")
                        .quality(info != null ? info.label : "unknown")
                        .build();
            }
        }

        log.info("最优链接: combined={}, video={}, audio={}",
                combined != null ? "1" : "0",
                video != null ? "1" : "0",
                audio != null ? "1" : "0");

        return DownloadLinks.builder()
                .combined(combined)
                .video(video)
                .audio(audio)
                .build();
    }

    private static class ApiConfig {
        final String apiKey;
        final String clientVersion;

        ApiConfig(String apiKey, String clientVersion) {
            this.apiKey = apiKey;
            this.clientVersion = clientVersion;
        }
    }

    private String getStringField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return "";
        return node.get(field).asText();
    }
}
