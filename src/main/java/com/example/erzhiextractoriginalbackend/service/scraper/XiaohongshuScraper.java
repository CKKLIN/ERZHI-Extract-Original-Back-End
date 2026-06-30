package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks.DownloadLink;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse.Author;
import com.example.erzhiextractoriginalbackend.util.XiaohongshuUrlParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.Cookie;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;

@Service
public class XiaohongshuScraper implements ScraperStrategy {

    private static final Logger log = LoggerFactory.getLogger(XiaohongshuScraper.class);

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final String STEALTH_SCRIPT =
            "Object.defineProperty(navigator, 'webdriver', { get: () => undefined });\n" +
            "window.chrome = { runtime: {} };\n" +
            "Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });\n" +
            "Object.defineProperty(navigator, 'languages', { get: () => ['zh-CN', 'zh', 'en'] });";

    /**
     * Extract note info from __INITIAL_STATE__ and return as JSON string.
     * Handles both normal (image-text) and video post types.
     */
    private static final String EXTRACT_SCRIPT =
            "() => {\n" +
            "  var state = window.__INITIAL_STATE__;\n" +
            "  if (!state || !state.note) return JSON.stringify({error: 'INITIAL_STATE_NOT_FOUND', noteType: null});\n" +
            "  var note = state.note;\n" +
            "  var noteDetail = (note.noteDetailMap || {})[Object.keys(note.noteDetailMap || {})[0]] || {};\n" +
            "  var noteData = noteDetail.note || {};\n" +
            "  var noteType = noteData.type || note.type || 'normal';\n" +
            "  var title = noteData.title || noteData.displayTitle || '';\n" +
            "  var desc = noteData.desc || noteData.description || '';\n" +
            "  var imageList = [];\n" +
            "  if (noteData.imageList && Array.isArray(noteData.imageList)) {\n" +
            "    imageList = noteData.imageList.map(function(img) {\n" +
            "      return {url: img.urlDefault || img.url || '', width: img.width || 0, height: img.height || 0};\n" +
            "    });\n" +
            "  }\n" +
            "  var videoInfo = null;\n" +
            "  if (noteType === 'video' && noteData.video) {\n" +
            "    var video = noteData.video;\n" +
            "    var media = video.media || {};\n" +
            "    var stream = media.stream || {};\n" +
            "    var streams = stream.h264 || stream.h265 || [];\n" +
            "    var masterUrl = stream.masterUrl || '';\n" +
            "    if (!masterUrl && streams.length > 0) {\n" +
            "      var best = streams.reduce(function(a, b) { return (a.bitrate || 0) > (b.bitrate || 0) ? a : b; });\n" +
            "      masterUrl = best.masterUrl || '';\n" +
            "    }\n" +
            "    var cover = video.image || video.cover || {};\n" +
            "    videoInfo = {\n" +
            "      masterUrl: masterUrl,\n" +
            "      coverUrl: cover.urlDefault || cover.url || '',\n" +
            "      duration: video.duration || 0,\n" +
            "      width: video.width || 0,\n" +
            "      height: video.height || 0\n" +
            "    };\n" +
            "  }\n" +
            "  var author = null;\n" +
            "  if (noteData.user) {\n" +
            "    author = {nickname: noteData.user.nickname || '', avatar: noteData.user.avatar || '', userId: noteData.user.userId || ''};\n" +
            "  }\n" +
            "  var interactInfo = noteData.interactInfo || {};\n" +
            "  return JSON.stringify({\n" +
            "    noteType: noteType,\n" +
            "    title: title,\n" +
            "    desc: desc,\n" +
            "    imageList: imageList,\n" +
            "    video: videoInfo,\n" +
            "    author: author,\n" +
            "    likes: interactInfo.likedCount || '0',\n" +
            "    collects: interactInfo.collectedCount || '0',\n" +
            "    comments: interactInfo.commentCount || '0',\n" +
            "    shares: interactInfo.shareCount || '0'\n" +
            "  });\n" +
            "}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean supports(String url) {
        return XiaohongshuUrlParser.isValidXiaohongshuUrl(url);
    }

    @Override
    public VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException {
        int timeout = 45000;
        if (options != null && options.containsKey("timeout")) {
            timeout = ((Number) options.get("timeout")).intValue();
        }

        BrowserContext context = null;
        try {
            context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1920, 1080)
                    .setUserAgent(USER_AGENT)
                    .setLocale("zh-CN"));

            // Inject cookies if provided
            if (options != null && options.containsKey("cookies")) {
                injectCookies(context, options);
            } else {
                log.info("未配置 cookies，尝试访问公开内容");
            }

            // Track captured media URLs as fallback
            Set<String> capturedMediaUrls = new HashSet<>();

            // Stealth script
            context.addInitScript(STEALTH_SCRIPT);

            Page page = context.newPage();

            // Listen for media URLs in network requests
            page.onRequest(request -> captureMediaUrl(request.url(), capturedMediaUrls));
            page.onResponse(response -> {
                String respUrl = response.url();
                String contentType = response.headers().get("content-type");
                if (contentType != null && (contentType.contains("video") || contentType.contains("image"))) {
                    captureMediaUrl(respUrl, capturedMediaUrls);
                }
                captureMediaUrl(respUrl, capturedMediaUrls);
            });

            // 1. Navigate
            log.info("正在访问: {}", url);
            try {
                page.navigate(url, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                        .setTimeout(timeout));
                log.info("页面加载完成，最终 URL: {}", page.url());
            } catch (Exception e) {
                log.warn("导航超时/出错: {}, 继续尝试提取...", e.getMessage());
            }

            // 2. Extract from window.__INITIAL_STATE__
            String json = safeEval(page, EXTRACT_SCRIPT);
            JsonNode extracted = null;
            if (json != null) {
                try {
                    extracted = objectMapper.readTree(json);
                } catch (Exception e) {
                    log.warn("解析 extract 结果失败: {}", e.getMessage());
                }
            }

            // 3. Fallback: try to get __INITIAL_STATE__ directly as JSON
            if (extracted == null || hasError(extracted, "INITIAL_STATE_NOT_FOUND")) {
                log.info("window 提取失败，尝试 HTML 回退...");
                try {
                    String fallbackJson = (String) page.evaluate(
                            "() => { try { return JSON.stringify(window.__INITIAL_STATE__); } catch(e) { return null; } }");
                    if (fallbackJson != null) {
                        JsonNode state = objectMapper.readTree(fallbackJson);
                        if (state != null && state.has("note") && !state.get("note").isNull()) {
                            // Re-inject and re-extract
                            page.evaluate("window.__INITIAL_STATE__ = " + fallbackJson);
                            String retryJson = safeEval(page, EXTRACT_SCRIPT);
                            if (retryJson != null) {
                                extracted = objectMapper.readTree(retryJson);
                            }
                        }
                    }
                } catch (Exception e) {
                    log.warn("HTML 回退失败: {}", e.getMessage());
                }
            }

            // 4. Check security interception
            if (extracted == null || hasError(extracted, "INITIAL_STATE_NOT_FOUND")) {
                try {
                    String pageUrl = page.url();
                    if (pageUrl.contains("/404/sec_") || pageUrl.contains("/sec_")) {
                        throw new IOException("小红书安全拦截，请尝试：1) 确保链接包含 xsec_token 参数 2) 配置登录态cookies");
                    }
                } catch (IOException e) {
                    throw e;
                } catch (Exception e) {
                    // ignore
                }
                throw new IOException("数据提取失败，页面结构可能已变化");
            }

            // 5. Determine post type and build response
            String noteType = getStringField(extracted, "noteType");

            if ("video".equals(noteType)) {
                return buildVideoPostResponse(extracted, capturedMediaUrls, page);
            } else {
                return buildImageTextPostResponse(extracted, capturedMediaUrls, page);
            }

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log.error("小红书爬取异常: {}", e.getMessage(), e);
            throw new IOException("页面解析失败，请稍后重试", e);
        } finally {
            if (context != null) {
                try {
                    context.close();
                } catch (Exception e) {
                    // ignore
                }
            }
        }
    }

    /**
     * Build response for video posts.
     */
    private VideoInfoResponse buildVideoPostResponse(JsonNode extracted, Set<String> capturedMediaUrls, Page page) {
        JsonNode videoInfo = extracted.get("video");
        String masterUrl = videoInfo != null ? getStringField(videoInfo, "masterUrl") : "";

        // Fallback: find video URL from captured network requests
        String finalVideoUrl = masterUrl;
        if (finalVideoUrl.isEmpty()) {
            finalVideoUrl = capturedMediaUrls.stream()
                    .filter(u -> u.contains(".mp4") || u.contains(".m3u8"))
                    .findFirst()
                    .orElse("");
        }

        if (finalVideoUrl.isEmpty()) {
            throw new RuntimeException("未找到可下载的视频地址");
        }

        DownloadLink combined = DownloadLink.builder()
                .url(finalVideoUrl)
                .type("combined")
                .quality(extractQuality(finalVideoUrl))
                .build();

        // Find separate video/audio tracks from captured requests
        DownloadLink video = capturedMediaUrls.stream()
                .filter(u -> u.contains("media-video") || u.contains("video-only"))
                .findFirst()
                .map(u -> DownloadLink.builder().url(u).type("video").build())
                .orElse(null);

        DownloadLink audio = capturedMediaUrls.stream()
                .filter(u -> u.contains("media-audio") || u.contains("audio-only"))
                .findFirst()
                .map(u -> DownloadLink.builder().url(u).type("audio").build())
                .orElse(null);

        DownloadLinks downloadLinks = DownloadLinks.builder()
                .combined(combined)
                .video(video)
                .audio(audio)
                .build();

        String coverUrl = videoInfo != null ? getStringField(videoInfo, "coverUrl") : "";
        long duration = videoInfo != null ? getLongField(videoInfo, "duration") : 0;
        int width = videoInfo != null ? getIntField(videoInfo, "width") : 0;
        int height = videoInfo != null ? getIntField(videoInfo, "height") : 0;

        // Duration is in milliseconds from Xiaohongshu, convert to seconds
        int durationSec = (int) (duration / 1000);

        Author author = buildAuthor(extracted);

        log.info("视频帖解析成功: combined={}, video={}, audio={}",
                combined != null ? "1" : "0",
                video != null ? "1" : "0",
                audio != null ? "1" : "0");

        return VideoInfoResponse.builder()
                .title(getStringField(extracted, "title").isEmpty() ? "小红书视频" : getStringField(extracted, "title"))
                .url(page.url())
                .description(getStringField(extracted, "desc"))
                .poster(coverUrl)
                .duration(durationSec)
                .width(width)
                .height(height)
                .downloadLinks(downloadLinks)
                .platform("xiaohongshu")
                .postType("video")
                .author(author)
                .build();
    }

    /**
     * Build response for image-text (normal) posts.
     */
    private VideoInfoResponse buildImageTextPostResponse(JsonNode extracted, Set<String> capturedMediaUrls, Page page) {
        // Collect images from extracted data
        List<Map<String, String>> images = new ArrayList<>();
        if (extracted.has("imageList") && extracted.get("imageList").isArray()) {
            for (JsonNode img : extracted.get("imageList")) {
                Map<String, String> entry = new LinkedHashMap<>();
                String imgUrl = getStringField(img, "url");
                if (!imgUrl.isEmpty()) {
                    entry.put("url", imgUrl);
                    entry.put("type", "image");
                    int w = getIntField(img, "width");
                    int h = getIntField(img, "height");
                    if (w > 0 && h > 0) {
                        entry.put("quality", w + "x" + h);
                    }
                    images.add(entry);
                }
            }
        }

        // Fallback: try to find images from captured network requests
        if (images.isEmpty()) {
            for (String capUrl : capturedMediaUrls) {
                if (capUrl.contains("xhscdn") || capUrl.contains("ci.xiaohongshu")) {
                    Map<String, String> entry = new LinkedHashMap<>();
                    entry.put("url", capUrl);
                    entry.put("type", "image");
                    images.add(entry);
                }
            }
        }

        if (images.isEmpty()) {
            throw new RuntimeException("未找到可下载的图片");
        }

        // Use the first image as poster
        String poster = images.get(0).get("url");

        String title = getStringField(extracted, "title");
        if (title.isEmpty()) {
            String desc = getStringField(extracted, "desc");
            title = desc.length() > 50 ? desc.substring(0, 50) : desc;
        }
        if (title.isEmpty()) {
            title = "小红书图文";
        }

        int firstWidth = 0;
        int firstHeight = 0;
        if (extracted.has("imageList") && extracted.get("imageList").isArray()
                && extracted.get("imageList").size() > 0) {
            JsonNode firstImg = extracted.get("imageList").get(0);
            firstWidth = getIntField(firstImg, "width");
            firstHeight = getIntField(firstImg, "height");
        }

        Author author = buildAuthor(extracted);

        log.info("图文帖解析成功: {} 张图片", images.size());

        return VideoInfoResponse.builder()
                .title(title)
                .url(page.url())
                .description(getStringField(extracted, "desc"))
                .poster(poster)
                .duration(0)
                .width(firstWidth)
                .height(firstHeight)
                .downloadLinks(DownloadLinks.builder().build())
                .platform("xiaohongshu")
                .postType("image-text")
                .author(author)
                .build();
    }

    /**
     * Inject cookies from options into the BrowserContext.
     */
    private void injectCookies(BrowserContext context, Map<String, Object> options) {
        try {
            Object cookiesObj = options.get("cookies");
            if (!(cookiesObj instanceof List)) return;
            List<?> cookiesList = (List<?>) cookiesObj;
            List<Cookie> cookies = new ArrayList<>();
            for (Object c : cookiesList) {
                if (!(c instanceof Map)) continue;
                Map<?, ?> cm = (Map<?, ?>) c;
                String name = String.valueOf(cm.get("name"));
                String value = String.valueOf(cm.get("value"));
                if (name.isEmpty()) continue;
                Cookie cookie = new Cookie(name, value);
                if (cm.containsKey("domain")) {
                    cookie.setDomain(String.valueOf(cm.get("domain")));
                }
                if (cm.containsKey("path")) {
                    cookie.setPath(String.valueOf(cm.get("path")));
                }
                cookies.add(cookie);
            }
            if (!cookies.isEmpty()) {
                context.addCookies(cookies);
                log.info("已注入 cookies: {} 条", cookies.size());
            }
        } catch (Exception e) {
            log.warn("注入 cookies 失败: {}", e.getMessage());
        }
    }

    /**
     * Check if a URL should be captured as a media URL (fallback).
     */
    private void captureMediaUrl(String url, Set<String> captured) {
        if (url != null && url.startsWith("http") &&
                (url.contains("xhscdn.com") || url.contains("sns-video")
                        || url.contains("ci.xiaohongshu") || url.contains(".mp4")
                        || url.contains(".m3u8") || url.contains("imageView2"))) {
            captured.add(url);
        }
    }

    /**
     * Safely evaluate a JS script on the page and return the result as String.
     */
    private String safeEval(Page page, String script) {
        try {
            Object result = page.evaluate(script);
            return result instanceof String ? (String) result : null;
        } catch (Exception e) {
            log.warn("evaluate 失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Check if the extracted result has a specific error string.
     */
    private boolean hasError(JsonNode node, String errorValue) {
        return node.has("error") && errorValue.equals(node.get("error").asText());
    }

    /**
     * Extract quality label from a media URL.
     */
    private String extractQuality(String url) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&](?:br|bitrate)=(\\d+)").matcher(url);
            if (m.find()) {
                int br = Integer.parseInt(m.group(1));
                if (br >= 1000) return String.format("%.1f Mbps", br / 1000.0);
                return br + " Kbps";
            }
            if (url.contains("m3u8")) return "HLS 自适应";
        } catch (Exception e) {
            // ignore
        }
        return null;
    }

    /**
     * Build Author from extracted data.
     */
    private Author buildAuthor(JsonNode extracted) {
        if (extracted.has("author") && !extracted.get("author").isNull()) {
            JsonNode authorNode = extracted.get("author");
            String nickname = getStringField(authorNode, "nickname");
            String avatar = getStringField(authorNode, "avatar");
            if (!nickname.isEmpty()) {
                return Author.builder().name(nickname).avatar(avatar).build();
            }
        }
        return null;
    }

    private String getStringField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return "";
        return node.get(field).asText();
    }

    private int getIntField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return 0;
        return node.get(field).asInt();
    }

    private long getLongField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return 0L;
        return node.get(field).asLong();
    }
}
