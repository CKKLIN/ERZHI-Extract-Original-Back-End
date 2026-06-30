package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks.DownloadLink;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse.Author;
import com.example.erzhiextractoriginalbackend.util.BilibiliUrlParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.time.Duration;
import java.util.*;

@Service
public class BilibiliScraper implements ScraperStrategy {

    private static final Logger log = LoggerFactory.getLogger(BilibiliScraper.class);

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final String STEALTH_SCRIPT =
            "Object.defineProperty(navigator, 'webdriver', { get: () => undefined });\n" +
            "window.chrome = { runtime: {} };\n" +
            "Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });\n" +
            "Object.defineProperty(navigator, 'languages', { get: () => ['zh-CN', 'zh', 'en'] });";

    private static final String EXTRACT_SCRIPT =
            "() => {\n" +
            "  var s = window.__INITIAL_STATE__;\n" +
            "  if (!s || !s.videoData) return null;\n" +
            "  var vd = s.videoData;\n" +
            "  var p = vd.pages && vd.pages[0] && vd.pages[0].dimension;\n" +
            "  var o = vd.owner ? { name: vd.owner.name || '', avatar: vd.owner.face || '' } : null;\n" +
            "  return JSON.stringify({\n" +
            "    bvid: vd.bvid || '',\n" +
            "    aid: vd.aid || 0,\n" +
            "    cid: vd.cid || 0,\n" +
            "    title: vd.title || '',\n" +
            "    desc: vd.desc || '',\n" +
            "    pic: vd.pic || '',\n" +
            "    duration: vd.duration || 0,\n" +
            "    width: (p && p.width) || 1920,\n" +
            "    height: (p && p.height) || 1080,\n" +
            "    owner: o\n" +
            "  });\n" +
            "}";

    private static final Map<Integer, String> QUALITY_LABELS = new LinkedHashMap<>();
    private static final Map<Integer, String> AUDIO_QUALITY_LABELS = new LinkedHashMap<>();

    static {
        QUALITY_LABELS.put(127, "8K超高清");
        QUALITY_LABELS.put(126, "杜比视界");
        QUALITY_LABELS.put(125, "4K超清");
        QUALITY_LABELS.put(120, "1080p高码率");
        QUALITY_LABELS.put(116, "1080p60帧");
        QUALITY_LABELS.put(112, "1080p高码率");
        QUALITY_LABELS.put(80, "1080p");
        QUALITY_LABELS.put(74, "720p60帧");
        QUALITY_LABELS.put(64, "720p");
        QUALITY_LABELS.put(32, "480p清晰");
        QUALITY_LABELS.put(16, "360p流畅");
        QUALITY_LABELS.put(6, "240p极速");

        AUDIO_QUALITY_LABELS.put(30280, "320Kbps");
        AUDIO_QUALITY_LABELS.put(30232, "128Kbps");
        AUDIO_QUALITY_LABELS.put(30216, "64Kbps");
    }

    @Autowired
    private WebClient webClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean supports(String url) {
        return BilibiliUrlParser.isValidBilibiliUrl(url);
    }

    @Override
    public VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException {
        int timeout = 40000;
        if (options != null && options.containsKey("timeout")) {
            timeout = ((Number) options.get("timeout")).intValue();
        }

        // Extract bvid from URL as backup
        String bvidFromUrl = BilibiliUrlParser.extractBvid(url);

        BrowserContext context = null;
        try {
            context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1280, 720)
                    .setUserAgent(USER_AGENT)
                    .setLocale("zh-CN"));
            context.addInitScript(STEALTH_SCRIPT);

            Page page = context.newPage();

            // 1. Navigate
            log.info("正在访问: {}", url);
            try {
                page.navigate(url, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                        .setTimeout(timeout));
                log.info("页面加载完成，最终 URL: {}", page.url());
            } catch (Exception e) {
                log.warn("导航超时/出错: {}, 继续...", e.getMessage());
            }

            // 2. Wait for __INITIAL_STATE__
            try {
                page.waitForFunction(
                        "() => { var s = window.__INITIAL_STATE__; return s && s.videoData && s.videoData.bvid; }",
                        new Page.WaitForFunctionOptions().setTimeout(15000));
            } catch (Exception e) {
                log.warn("等待 __INITIAL_STATE__ 超时，尝试回退...");
            }

            // 3. Extract video metadata
            String json = (String) page.evaluate(EXTRACT_SCRIPT);
            JsonNode videoMeta = null;
            String bvid = null;
            long cid = 0;
            String title = "";
            String desc = "";
            String pic = "";
            int duration = 0;
            int width = 1920;
            int height = 1080;
            String authorName = null;
            String authorAvatar = null;

            if (json != null) {
                videoMeta = objectMapper.readTree(json);
                bvid = getStringField(videoMeta, "bvid");
                cid = getLongField(videoMeta, "cid");
                title = getStringField(videoMeta, "title");
                desc = getStringField(videoMeta, "desc");
                pic = getStringField(videoMeta, "pic");
                duration = getIntField(videoMeta, "duration");
                width = getIntField(videoMeta, "width", 1920);
                height = getIntField(videoMeta, "height", 1080);
                if (videoMeta.has("owner") && !videoMeta.get("owner").isNull() && videoMeta.get("owner").has("name")) {
                    authorName = getStringField(videoMeta.get("owner"), "name");
                    authorAvatar = getStringField(videoMeta.get("owner"), "avatar");
                }
            }

            // Fallback: if no meta, try bvid from URL
            if (bvid == null || bvid.isEmpty()) {
                if (bvidFromUrl != null) {
                    bvid = bvidFromUrl;
                    log.info("从 URL 提取到 BV 号: {}", bvid);
                } else {
                    throw new IOException("无法提取视频信息，请确认链接有效");
                }
            }

            log.info("视频: {}, 标题: {}", bvid, title.length() > 30 ? title.substring(0, 30) : title);

            // Ensure cid is available
            if (cid == 0) {
                log.info("缺少 cid，尝试从 view API 获取: {}", bvid);
                String viewJson = fetchViewData(bvid);
                if (viewJson != null) {
                    JsonNode viewData = objectMapper.readTree(viewJson);
                    if (viewData.has("data") && !viewData.get("data").isNull()) {
                        JsonNode data = viewData.get("data");
                        cid = getLongField(data, "cid");
                        if (title.isEmpty()) title = getStringField(data, "title");
                        if (desc.isEmpty()) desc = getStringField(data, "desc");
                        if (pic.isEmpty()) pic = getStringField(data, "pic");
                        if (duration == 0) duration = getIntField(data, "duration");
                    }
                }
                if (cid == 0) {
                    throw new IOException("无法获取视频播放信息 (cid)");
                }
            }

            // 4. Call playurl API
            String cookieStr = buildCookieString(options);
            String playJson = fetchPlayUrl(bvid, cid, cookieStr);

            // 5. Build download links
            DownloadLinks downloadLinks = null;

            if (playJson != null) {
                JsonNode playData = objectMapper.readTree(playJson);
                int apiCode = getIntField(playData, "code");
                if (apiCode == 0 && playData.has("data") && !playData.get("data").isNull()) {
                    JsonNode data = playData.get("data");

                    if (data.has("dash")) {
                        // DASH streams
                        JsonNode dash = data.get("dash");
                        DownloadLink video = null;
                        DownloadLink audio = null;

                        if (dash.has("video") && dash.get("video").isArray() && dash.get("video").size() > 0) {
                            List<JsonNode> videos = new ArrayList<>();
                            dash.get("video").forEach(videos::add);
                            JsonNode best = pickBestById(videos);
                            if (best != null) {
                                String urlPrimary = getStringField(best, "baseUrl");
                                if (urlPrimary.isEmpty()) urlPrimary = getStringField(best, "base_url");
                                if (!urlPrimary.isEmpty()) {
                                    int qualityId = getIntField(best, "id");
                                    video = DownloadLink.builder()
                                            .url(urlPrimary)
                                            .type("video")
                                            .quality(QUALITY_LABELS.getOrDefault(qualityId, "quality-" + qualityId))
                                            .build();
                                }
                            }
                        }

                        if (dash.has("audio") && dash.get("audio").isArray() && dash.get("audio").size() > 0) {
                            List<JsonNode> audios = new ArrayList<>();
                            dash.get("audio").forEach(audios::add);
                            JsonNode best = pickBestById(audios);
                            if (best != null) {
                                String urlPrimary = getStringField(best, "baseUrl");
                                if (urlPrimary.isEmpty()) urlPrimary = getStringField(best, "base_url");
                                if (!urlPrimary.isEmpty()) {
                                    int qualityId = getIntField(best, "id");
                                    audio = DownloadLink.builder()
                                            .url(urlPrimary)
                                            .type("audio")
                                            .quality(AUDIO_QUALITY_LABELS.getOrDefault(qualityId, "quality-" + qualityId))
                                            .build();
                                }
                            }
                        }

                        downloadLinks = DownloadLinks.builder()
                                .combined(null)
                                .video(video)
                                .audio(audio)
                                .build();

                        log.info("DASH 流: video={}, audio={}",
                                video != null ? video.getQuality() : "无",
                                audio != null ? audio.getQuality() : "无");
                    } else if (data.has("durl")) {
                        // FLV fallback
                        JsonNode durlArr = data.get("durl");
                        if (durlArr.isArray() && durlArr.size() > 0) {
                            DownloadLink bestDurl = null;
                            long maxSize = 0;
                            for (JsonNode durl : durlArr) {
                                long size = getLongField(durl, "size");
                                String durlUrl = getStringField(durl, "url");
                                if (!durlUrl.isEmpty() && size >= maxSize) {
                                    maxSize = size;
                                    int qualityId = getIntField(data, "quality");
                                    bestDurl = DownloadLink.builder()
                                            .url(durlUrl)
                                            .type("combined")
                                            .quality(QUALITY_LABELS.getOrDefault(qualityId, "unknown"))
                                            .build();
                                }
                            }
                            downloadLinks = DownloadLinks.builder()
                                    .combined(bestDurl)
                                    .build();
                        }
                        log.info("FLV 流 (无 DASH)");
                    }
                }
            }

            // 6. Build response
            String normalizedUrl = "https://www.bilibili.com/video/" + bvid;
            String poster = "";
            if (pic.startsWith("http")) {
                poster = pic;
            } else if (pic.startsWith("//")) {
                poster = "https:" + pic;
            } else if (!pic.isEmpty()) {
                poster = "https:" + pic;
            }

            Author author = authorName != null ? Author.builder()
                    .name(authorName)
                    .avatar(authorAvatar != null ? authorAvatar : "")
                    .build() : null;

            return VideoInfoResponse.builder()
                    .title(title.isEmpty() ? "未知标题" : title)
                    .url(normalizedUrl)
                    .description(desc)
                    .poster(poster)
                    .duration(duration)
                    .width(width)
                    .height(height)
                    .downloadLinks(downloadLinks)
                    .platform("bilibili")
                    .postType("video")
                    .author(author)
                    .build();

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            log.error("Bilibili 爬取异常: {}", e.getMessage(), e);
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
     * Call the Bilibili playurl API to get DASH/FLV stream URLs.
     */
    private String fetchPlayUrl(String bvid, long cid, String cookies) {
        try {
            String apiUrl = "https://api.bilibili.com/x/player/playurl?bvid=" + bvid
                    + "&cid=" + cid + "&qn=127&fnval=4048&fourk=1&platform=html5";

            WebClient.RequestHeadersSpec<?> spec = webClient.get()
                    .uri(apiUrl)
                    .header("Referer", "https://www.bilibili.com/")
                    .header("User-Agent", USER_AGENT);

            if (cookies != null && !cookies.isEmpty()) {
                spec = spec.header("Cookie", cookies);
            }

            return spec.retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(15));
        } catch (Exception e) {
            log.warn("Playurl API 请求失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Call the Bilibili view API as fallback to get video basic info (including cid).
     */
    private String fetchViewData(String bvid) {
        try {
            String apiUrl = "https://api.bilibili.com/x/web-interface/view?bvid=" + bvid;
            return webClient.get()
                    .uri(apiUrl)
                    .header("Referer", "https://www.bilibili.com/")
                    .header("User-Agent", USER_AGENT)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(10));
        } catch (Exception e) {
            log.warn("View API 请求失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Build a cookie string from options for the API request.
     */
    private String buildCookieString(Map<String, Object> options) {
        if (options == null || !options.containsKey("cookies")) return "";
        try {
            Object cookiesObj = options.get("cookies");
            if (!(cookiesObj instanceof List)) return "";
            List<?> cookiesList = (List<?>) cookiesObj;
            StringBuilder sb = new StringBuilder();
            for (Object c : cookiesList) {
                if (!(c instanceof Map)) continue;
                Map<?, ?> cookie = (Map<?, ?>) c;
                String name = String.valueOf(cookie.get("name"));
                String value = String.valueOf(cookie.get("value"));
                if (sb.length() > 0) sb.append("; ");
                sb.append(name).append("=").append(value);
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("Failed to build cookie string: {}", e.getMessage());
            return "";
        }
    }

    /**
     * Sort a list of DASH stream nodes by id descending and return the best one.
     */
    private JsonNode pickBestById(List<JsonNode> nodes) {
        if (nodes == null || nodes.isEmpty()) return null;
        nodes.sort((a, b) -> Integer.compare(getIntField(b, "id"), getIntField(a, "id")));
        return nodes.get(0);
    }

    private String getStringField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return "";
        return node.get(field).asText();
    }

    private int getIntField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return 0;
        return node.get(field).asInt();
    }

    private int getIntField(JsonNode node, String field, int defaultValue) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return defaultValue;
        return node.get(field).asInt(defaultValue);
    }

    private long getLongField(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return 0L;
        return node.get(field).asLong();
    }
}
