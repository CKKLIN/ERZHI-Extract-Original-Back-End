package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.model.entity.VideoRecord;
import com.example.erzhiextractoriginalbackend.model.enums.Platform;
import com.example.erzhiextractoriginalbackend.repository.VideoRecordRepository;
import com.example.erzhiextractoriginalbackend.repository.WeixinCookieRepository;
import com.example.erzhiextractoriginalbackend.service.scraper.ScraperStrategy;
import com.example.erzhiextractoriginalbackend.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import java.util.*;

/**
 * Unified entry point for video info extraction across all platforms.
 *
 * <p>Orchestrates URL extraction, platform detection, scraper strategy selection,
 * execution, and persistence.
 */
@Service
public class VideoService {

    private static final Logger log = LoggerFactory.getLogger(VideoService.class);

    @Autowired
    private List<ScraperStrategy> scraperStrategies;

    @Autowired
    private PlaywrightService playwrightService;

    @Autowired
    private VideoRecordRepository videoRecordRepository;

    @Autowired
    private WeixinCookieRepository weixinCookieRepository;

    @Autowired
    private WeixinBridgeClient weixinBridgeClient;

    @Autowired(required = false)
    private HttpServletRequest request;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${app.weixin.bridge-wait:30}")
    private int bridgeWaitSeconds;

    @Value("${app.timeout.weixin:30000}")
    private int timeoutWeixin;

    @Value("${app.timeout.douyin:40000}")
    private int timeoutDouyin;

    @Value("${app.timeout.xiaohongshu:45000}")
    private int timeoutXiaohongshu;

    @Value("${app.timeout.bilibili:45000}")
    private int timeoutBilibili;

    @Value("${app.timeout.kuaishou:40000}")
    private int timeoutKuaishou;

    @Value("${app.timeout.youtube:30000}")
    private int timeoutYoutube;

    @Value("${app.timeout.server:300000}")
    private int timeoutServer;

    /**
     * Extract video info from a URL (or share text containing a URL).
     *
     * @param rawInput the raw input URL or share text
     * @param openid   optional WeChat openid for authenticated requests
     * @return VideoInfoResponse with extracted video metadata and download links
     */
    public VideoInfoResponse getVideoInfo(String rawInput, String openid) throws Exception {
        long startTime = System.currentTimeMillis();

        if (rawInput == null || rawInput.trim().isEmpty()) {
            throw new IllegalArgumentException("请提供视频链接");
        }

        String trimmedInput = rawInput.trim();

        // 1. Extract URL from text if it's share text (非纯URL)
        String extractedUrl = trimmedInput;
        if (!trimmedInput.startsWith("http://") && !trimmedInput.startsWith("https://")) {
            // Try each platform's parser to extract URL from share text
            String dyUrl = UrlParser.extractFirstUrl(trimmedInput);
            // Platform-specific extractors (handles short URLs, share codes, etc.)
            String xhsUrl = XiaohongshuUrlParser.extractXiaohongshuUrlFromText(trimmedInput);
            String biliUrl = BilibiliUrlParser.extractBilibiliUrlFromText(trimmedInput);
            String ksUrl = KuaishouUrlParser.extractKuaishouUrlFromText(trimmedInput);
            String ytUrl = YoutubeUrlParser.extractYouTubeUrlFromText(trimmedInput);
            String wxUrl = WeixinUrlParser.extractWeixinUrlFromText(trimmedInput);

            // Priority: xiaohongshu > bilibili > weixin > kuaishou > youtube > douyin
            if (xhsUrl != null) {
                extractedUrl = xhsUrl;
            } else if (biliUrl != null) {
                extractedUrl = biliUrl;
            } else if (wxUrl != null) {
                extractedUrl = wxUrl;
            } else if (ksUrl != null) {
                extractedUrl = ksUrl;
            } else if (ytUrl != null) {
                extractedUrl = ytUrl;
            } else if (dyUrl != null && UrlParser.isShareText(trimmedInput)) {
                extractedUrl = dyUrl;
            }
        }

        // 2. Detect platform from URL
        Platform platform = PlatformUtils.detectPlatform(extractedUrl);
        if (platform == null) {
            throw new IllegalArgumentException("不支持的平台，目前支持抖音、小红书、B站、快手、YouTube和视频号");
        }

        // 3. Normalize URL by platform
        String normalizedUrl = normalizeByPlatform(platform, extractedUrl);

        // 4. Validate URL
        validateByPlatform(platform, normalizedUrl);

        // 5. Find matching scraper strategy
        ScraperStrategy scraper = scraperStrategies.stream()
                .filter(s -> s.supports(normalizedUrl))
                .findFirst()
                .orElse(null);

        if (scraper == null) {
            throw new IllegalArgumentException("不支持的平台: " + platform.getName());
        }

        // 6. For weixin platform: try bridge proxy first, fall back to Playwright
        VideoInfoResponse result;

        if (platform == Platform.WEIXIN && weixinBridgeClient.isHealthy()) {
            result = tryBridgeThenScraper(scraper, normalizedUrl, platform, openid);
        } else {
            // 7. Build options & execute scraper (other platforms / no bridge)
            Map<String, Object> options = new HashMap<>();
            options.put("timeout", getTimeoutForPlatform(platform));

            if (platform == Platform.WEIXIN) {
                List<Map<String, String>> cookies = loadWeixinCookies();
                options.put("cookies", cookies);
            }

            boolean needsBrowser = scraper.needsBrowser();

            if (needsBrowser) {
                var browser = playwrightService.getBrowser();
                if (browser == null) {
                    throw new IllegalStateException("浏览器未就绪，请稍后重试");
                }
                result = scraper.scrape(browser, normalizedUrl, options);
            } else {
                // Some scrapers (e.g. YouTube) don't need browser
                result = scraper.scrape(null, normalizedUrl, options);
            }
        }

        // 8. Save to VideoRecord entity
        try {
            VideoRecord record = buildVideoRecord(result, normalizedUrl, platform, openid, startTime);
            videoRecordRepository.save(record);
        } catch (Exception e) {
            log.warn("[video] Failed to save video record: {}", e.getMessage());
        }

        long elapsed = System.currentTimeMillis() - startTime;
        log.info("[video] Request complete: {} ({}ms, {})",
                normalizedUrl, elapsed, result != null ? "success" : "failed");

        return result;
    }

    /**
     * 视频号平台：优先走桥接代理，失败则降级到 Playwright。
     */
    private VideoInfoResponse tryBridgeThenScraper(ScraperStrategy scraper, String url,
                                                    Platform platform, String openid)
            throws java.io.IOException {
        // 1. 尝试桥接代理
        log.info("[video] Trying bridge proxy for weixin: {}", url);
        VideoInfoResponse bridgeResult = weixinBridgeClient.parse(url, bridgeWaitSeconds);

        if (bridgeResult != null && hasValidDownloadLink(bridgeResult)) {
            log.info("[video] Bridge proxy success, skipping Playwright fallback");
            return bridgeResult;
        }

        // 2. 降级到 Playwright（获取基本信息，可能没有下载链接）
        log.info("[video] Bridge proxy failed or returned no download link, falling back to Playwright");

        Map<String, Object> options = new HashMap<>();
        options.put("timeout", getTimeoutForPlatform(platform));
        List<Map<String, String>> cookies = loadWeixinCookies();
        options.put("cookies", cookies);

        var browser = playwrightService.getBrowser();
        if (browser == null) {
            throw new IllegalStateException("浏览器未就绪，请稍后重试");
        }
        return scraper.scrape(browser, url, options);
    }

    /**
     * 检查 VideoInfoResponse 是否包含有效的下载链接。
     */
    private boolean hasValidDownloadLink(VideoInfoResponse response) {
        if (response == null || response.getDownloadLinks() == null) return false;
        DownloadLinks links = response.getDownloadLinks();
        return (links.getCombined() != null && links.getCombined().getUrl() != null
                && !links.getCombined().getUrl().isEmpty())
                || (links.getVideo() != null && links.getVideo().getUrl() != null
                && !links.getVideo().getUrl().isEmpty());
    }

    private String normalizeByPlatform(Platform platform, String url) {
        switch (platform) {
            case XIAOHONGSHU:
                return XiaohongshuUrlParser.normalizeXiaohongshuUrl(url);
            case DOUYIN:
                return com.example.erzhiextractoriginalbackend.util.DouyinUrlParser.normalizeUrl(url);
            case BILIBILI:
                return BilibiliUrlParser.normalizeBilibiliUrl(url);
            case KUAISHOU:
                return KuaishouUrlParser.normalizeKuaishouUrl(url);
            case YOUTUBE:
                return YoutubeUrlParser.normalizeYouTubeUrl(url);
            case WEIXIN:
                return WeixinUrlParser.normalizeWeixinUrl(url);
            default:
                return url;
        }
    }

    private void validateByPlatform(Platform platform, String url) {
        boolean valid;
        String errorMsg;

        switch (platform) {
            case XIAOHONGSHU:
                valid = XiaohongshuUrlParser.isValidXiaohongshuUrl(url);
                errorMsg = "请输入有效的小红书笔记链接";
                break;
            case DOUYIN:
                valid = DouyinUrlParser.isValidDouyinUrl(url);
                errorMsg = "请输入有效的抖音视频链接";
                break;
            case BILIBILI:
                valid = BilibiliUrlParser.isValidBilibiliUrl(url);
                errorMsg = "请输入有效的B站视频链接";
                break;
            case KUAISHOU:
                valid = KuaishouUrlParser.isValidKuaishouUrl(url);
                errorMsg = "请输入有效的快手视频链接";
                break;
            case YOUTUBE:
                valid = YoutubeUrlParser.isValidYouTubeUrl(url);
                errorMsg = "请输入有效的 YouTube 视频链接";
                break;
            case WEIXIN:
                // WeixinScraper does its own validation; this is just a basic check
                valid = WeixinUrlParser.isValidWeixinUrl(url);
                errorMsg = "请输入有效的视频号链接";
                break;
            default:
                valid = false;
                errorMsg = "不支持的平台";
                break;
        }

        if (!valid) {
            throw new IllegalArgumentException(errorMsg);
        }
    }

    private int getTimeoutForPlatform(Platform platform) {
        switch (platform) {
            case WEIXIN:
                return timeoutWeixin;
            case DOUYIN:
                return timeoutDouyin;
            case XIAOHONGSHU:
                return timeoutXiaohongshu;
            case BILIBILI:
                return timeoutBilibili;
            case KUAISHOU:
                return timeoutKuaishou;
            case YOUTUBE:
                return timeoutYoutube;
            default:
                return timeoutServer;
        }
    }

    /**
     * Load the latest batch of Weixin cookies from the database.
     */
    private List<Map<String, String>> loadWeixinCookies() {
        try {
            List<com.example.erzhiextractoriginalbackend.model.entity.WeixinCookie> cookies =
                    weixinCookieRepository.findAllByOrderByCreatedAtDesc();

            if (cookies.isEmpty()) return Collections.emptyList();

            // Group by batchId, take the latest batch
            Map<String, List<com.example.erzhiextractoriginalbackend.model.entity.WeixinCookie>> byBatch =
                    new LinkedHashMap<>();
            for (var c : cookies) {
                byBatch.computeIfAbsent(c.getBatchId(), k -> new ArrayList<>()).add(c);
            }

            String latestBatch = byBatch.keySet().iterator().next();
            List<com.example.erzhiextractoriginalbackend.model.entity.WeixinCookie> latestCookies =
                    byBatch.get(latestBatch);

            List<Map<String, String>> result = new ArrayList<>();
            for (var c : latestCookies) {
                Map<String, String> cookieMap = new HashMap<>();
                cookieMap.put("name", c.getCookieName());
                cookieMap.put("value", c.getCookieValue());
                cookieMap.put("domain", c.getDomain() != null ? c.getDomain() : ".qq.com");
                cookieMap.put("path", c.getPath() != null ? c.getPath() : "/");
                if (c.getExpires() != null) {
                    cookieMap.put("expires", String.valueOf(c.getExpires()));
                }
                result.add(cookieMap);
            }
            return result;
        } catch (Exception e) {
            log.warn("[video] Failed to load Weixin cookies: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private VideoRecord buildVideoRecord(VideoInfoResponse data, String normalizedUrl,
                                         Platform platform, String openid, long startTime) {
        VideoRecord record = new VideoRecord();
        record.setPlatform(platform.getKey());
        record.setSourceUrl(normalizedUrl);
        record.setNormalizedUrl(normalizedUrl);
        record.setOpenid(openid);
        record.setTitle(data.getTitle());
        record.setDescription(data.getDescription());
        record.setPoster(data.getPoster());
        record.setDuration(data.getDuration());
        record.setWidth(data.getWidth());
        record.setHeight(data.getHeight());
        record.setPostType(data.getPostType());

        if (data.getAuthor() != null) {
            record.setAuthorName(data.getAuthor().getName());
            record.setAuthorAvatar(data.getAuthor().getAvatar());
        }

        if (data.getDownloadLinks() != null) {
            try {
                record.setDownloadLinks(objectMapper.writeValueAsString(data.getDownloadLinks()));
            } catch (Exception e) {
                log.warn("[video] Failed to serialize download links: {}", e.getMessage());
            }
        }

        if (request != null) {
            record.setIpAddress(request.getRemoteAddr());
        }

        int elapsed = (int) (System.currentTimeMillis() - startTime);
        record.setElapsedMs(elapsed);
        record.setSuccess(true);

        return record;
    }
}
