package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.Map;

/**
 * 与 Python WeixinProxyBridge 通信的客户端。
 *
 * <p>桥接服务运行在 Windows 上，负责：
 * <ol>
 *   <li>运行 MITM HTTPS 代理，捕获微信 PC 客户端视频流量</li>
 *   <li>接收 Java 后端发来的视频号链接</li>
 *   <li>等待代理从微信 WebView 中截获视频 CDN 地址</li>
 *   <li>将视频 URL 返回给 Java 后端</li>
 * </ol>
 *
 * <p>超时/不可用时调用方应降级到 {@code WeixinScraper}（Playwright 模式）。
 */
@Service
public class WeixinBridgeClient {

    private static final Logger log = LoggerFactory.getLogger(WeixinBridgeClient.class);

    private final ObjectMapper objectMapper;
    private final WebClient webClient;

    @Value("${app.weixin.bridge-url:}")
    private String bridgeUrl;

    @Value("${app.weixin.bridge-timeout:35}")
    private int bridgeTimeoutSeconds;

    public WeixinBridgeClient(ObjectMapper objectMapper,
                              @Value("${app.weixin.bridge-url:}") String bridgeUrl) {
        this.objectMapper = objectMapper;
        this.bridgeUrl = bridgeUrl;
        this.webClient = WebClient.builder().build();
    }

    /**
     * 桥接服务是否已配置。
     */
    public boolean isConfigured() {
        return bridgeUrl != null && !bridgeUrl.isBlank();
    }

    /**
     * 检查桥接服务是否在线。
     *
     * @return true 如果桥接服务健康检查通过
     */
    public boolean isHealthy() {
        if (!isConfigured()) return false;

        try {
            String response = webClient.get()
                    .uri(bridgeUrl + "/api/health")
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(5))
                    .block();
            if (response != null && response.contains("\"status\":\"ok\"")) {
                return true;
            }
        } catch (Exception e) {
            log.debug("[bridge] Health check failed: {}", e.getMessage());
        }
        return false;
    }

    /**
     * 获取代理状态。
     *
     * @return 代理状态 JSON 字符串，或 null
     */
    public JsonNode getProxyStatus() {
        if (!isConfigured()) return null;

        try {
            String response = webClient.get()
                    .uri(bridgeUrl + "/api/proxy/status")
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(5))
                    .block();
            return objectMapper.readTree(response);
        } catch (Exception e) {
            log.warn("[bridge] Failed to get proxy status: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 提交视频号链接到桥接服务进行解析。
     *
     * <p>工作流程：
     * <ol>
     *   <li>Java → Bridge: POST /api/parse { url, waitSeconds }</li>
     *   <li>Bridge 的 MITM 代理监听微信 PC 客户端流量</li>
     *   <li>用户在微信中打开该视频 → 代理捕获视频 CDN URL</li>
     *   <li>Bridge → Java: { success: true, data: { ... } }</li>
     * </ol>
     *
     * @param sourceUrl    视频号原始链接
     * @param waitSeconds  最长等待秒数
     * @return VideoInfoResponse 如果成功，否则 null
     */
    public VideoInfoResponse parse(String sourceUrl, int waitSeconds) {
        if (!isConfigured()) {
            log.warn("[bridge] Bridge URL not configured, skipping");
            return null;
        }

        log.info("[bridge] Sending parse request: {} (wait {}s)",
                sourceUrl.substring(0, Math.min(80, sourceUrl.length())), waitSeconds);

        try {
            Map<String, Object> body = Map.of(
                    "url", sourceUrl,
                    "waitSeconds", Math.min(waitSeconds, 120)
            );

            String response = webClient.post()
                    .uri(bridgeUrl + "/api/parse")
                    .header("Content-Type", "application/json")
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(waitSeconds + 5))
                    .retryWhen(Retry.backoff(1, Duration.ofSeconds(2)))
                    .block();

            if (response == null) {
                log.warn("[bridge] Empty response");
                return null;
            }

            JsonNode json = objectMapper.readTree(response);

            if (!json.has("success") || !json.get("success").asBoolean()) {
                String error = json.has("error")
                        ? json.get("error").asText()
                        : "Bridge returned failure";
                log.warn("[bridge] Parse failed: {}", error);
                return null;
            }

            JsonNode data = json.get("data");
            if (data == null) {
                log.warn("[bridge] No data in response");
                return null;
            }

            VideoInfoResponse result = parseBridgeResponse(data);
            log.info("[bridge] Parse success: title={}, hasVideoUrl={}",
                    result.getTitle(),
                    result.getDownloadLinks() != null
                            && result.getDownloadLinks().getCombined() != null);
            return result;

        } catch (WebClientResponseException e) {
            log.warn("[bridge] HTTP {} from bridge: {}", e.getStatusCode(), e.getMessage());
            return null;
        } catch (Exception e) {
            log.warn("[bridge] Request failed: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 将桥接服务返回的 JSON 转换为 VideoInfoResponse。
     */
    private VideoInfoResponse parseBridgeResponse(JsonNode data) {
        try {
            // 如果 data 结构与 VideoInfoResponse 完全一致，直接反序列化
            return objectMapper.treeToValue(data, VideoInfoResponse.class);
        } catch (Exception e) {
            log.debug("[bridge] Direct deserialization failed, building manually: {}", e.getMessage());
        }

        // 手动构建（兼容 bridge 返回格式与 VideoInfoResponse 不一致的情况）
        String title = safeText(data, "title", "未知标题");
        String url = safeText(data, "url", "");
        String poster = safeText(data, "poster", "");
        String description = safeText(data, "description", "");
        int duration = safeInt(data, "duration", 0);
        int width = safeInt(data, "width", 0);
        int height = safeInt(data, "height", 0);

        // 构建 downloadLinks
        DownloadLinks downloadLinks = null;
        JsonNode dlNode = data.get("downloadLinks");
        if (dlNode != null) {
            DownloadLinks.DownloadLink combinedLink = buildDownloadLink(dlNode, "combined");
            DownloadLinks.DownloadLink videoLink = buildDownloadLink(dlNode, "video");
            DownloadLinks.DownloadLink audioLink = buildDownloadLink(dlNode, "audio");

            if (combinedLink != null || videoLink != null || audioLink != null) {
                downloadLinks = DownloadLinks.builder()
                        .combined(combinedLink)
                        .video(videoLink)
                        .audio(audioLink)
                        .build();
            }
        }

        // 构建 author
        VideoInfoResponse.Author author = null;
        JsonNode authorNode = data.get("author");
        if (authorNode != null) {
            String authorName = safeText(authorNode, "name", "");
            String authorAvatar = safeText(authorNode, "avatar", "");
            if (!authorName.isEmpty()) {
                author = VideoInfoResponse.Author.builder()
                        .name(authorName)
                        .avatar(authorAvatar)
                        .build();
            }
        }

        return VideoInfoResponse.builder()
                .title(title)
                .url(url)
                .description(description)
                .poster(poster)
                .duration(duration)
                .width(width)
                .height(height)
                .downloadLinks(downloadLinks)
                .platform("weixin")
                .postType("video")
                .author(author)
                .build();
    }

    private DownloadLinks.DownloadLink buildDownloadLink(JsonNode parent, String key) {
        JsonNode node = parent.get(key);
        if (node == null || node.isNull()) return null;

        String url = safeText(node, "url", "");
        if (url.isEmpty()) return null;

        return DownloadLinks.DownloadLink.builder()
                .url(url)
                .type(safeText(node, "type", key))
                .quality(safeText(node, "quality", null))
                .build();
    }

    // ---- helper methods ----

    private String safeText(JsonNode node, String field, String defaultValue) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return defaultValue;
        String text = child.asText();
        return text != null && !text.isEmpty() ? text : defaultValue;
    }

    private int safeInt(JsonNode node, String field, int defaultValue) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return defaultValue;
        return child.asInt(defaultValue);
    }
}
