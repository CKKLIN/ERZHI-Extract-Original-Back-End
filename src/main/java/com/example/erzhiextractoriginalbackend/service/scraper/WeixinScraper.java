package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks.DownloadLink;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse.Author;
import com.example.erzhiextractoriginalbackend.util.WeixinUrlParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * WeChat Channels (视频号) scraper.
 *
 * <p>Strategy (by priority):
 * <ol>
 *   <li>Extract feedId from SSR/SPA state then call WeChat internal API for structured data</li>
 *   <li>Extract from page &lt;video&gt; elements + network request interception, classify and pick best</li>
 * </ol>
 *
 * <p>Important: Channels content requires WeChat/QQ login cookies to obtain video download links.
 * Pass cookies via options map.
 */
@Component
public class WeixinScraper implements ScraperStrategy {

    private static final Logger log = LoggerFactory.getLogger(WeixinScraper.class);

    // ========================================================================
    // Evaluate Scripts (copied from JS template literals; \\ patterns are the
    // same in Java text blocks as in JS template literals)
    // ========================================================================

    private static final String STEALTH_SCRIPT = """
            Object.defineProperty(navigator, 'webdriver', { get: () => undefined });
            window.chrome = { runtime: {} };
            Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });
            Object.defineProperty(navigator, 'languages', { get: () => ['zh-CN', 'zh', 'en'] });
            """;

    private static final String DISMISS_SCRIPT = """
            (function() {
              function shouldSkip(el) {
                var current = el;
                while (current && current !== document.body) {
                  var cls = (current.className || '').toString().toLowerCase();
                  var id = (current.id || '').toLowerCase();
                  if (/login|qrcode|qr-code/.test(cls + ' ' + id)) return true;
                  current = current.parentElement;
                }
                return false;
              }
              var selectors = [
                '[class*="dialog"]', '[class*="modal"]', '[class*="popup"]',
                '[class*="mask"]', '[class*="overlay"]', '[class*="guide"]',
                '[class*="close-btn"]', '[class*="download-app"]', '[class*="open-app"]',
              ];
              selectors.forEach(function(sel) {
                document.querySelectorAll(sel).forEach(function(el) {
                  try { if (!shouldSkip(el)) el.remove(); } catch(e) {}
                });
              });
              document.querySelectorAll('[class*="close"], [class*="Close"], [role="button"][aria-label*="\\u5173\\u95ed"]').forEach(function(el) {
                try { if (!shouldSkip(el)) el.click(); } catch(e) {}
              });
              document.body.style.overflow = 'auto';
              document.documentElement.style.overflow = 'auto';
            })();
            """;

    private static final String CHECK_LOGIN_STATE = """
            (function() {
              var html = document.body ? document.body.innerHTML : '';
              var pageText = document.body ? (document.body.innerText || '') : '';
              var hasQrcode = document.querySelector('img[src*="qrcode"], img[src*="qr"], [class*="qrcode"], [class*="qr-code"], canvas');
              var hasLoginBtn = document.querySelector('[class*="login-btn"], [class*="login__"], a[href*="login"]');
              var hasLoginText = /\\u626b\\u7801|\\u4e8c\\u7ef4\\u7801|qrcode|login/i.test(pageText.substring(0, 500));
              var hasUserAvatar = document.querySelector('img[class*="avatar"], [class*="avatar"] img, [class*="head-img"] img');
              var hasNickname = document.querySelector('[class*="nickname"], [class*="finder-name"], [class*="author-name"]');
              return {
                hasQrcode: !!hasQrcode,
                hasLoginBtn: !!hasLoginBtn,
                hasLoginText: hasLoginText,
                hasUserAvatar: !!hasUserAvatar,
                hasNickname: !!hasNickname,
                title: document.title || '',
              };
            })();
            """;

    private static final String EXTRACT_STATE_SCRIPT = """
            (function() {
              var result = { feedId: null, objectId: null, title: '', author: null, poster: '', videoUrl: '', duration: 0, width: 0, height: 0 };

              var stateCandidates = [
                window.__NUXT__,
                window.__INITIAL_STATE__,
                window.__SSR_DATA__,
                window.__NEXT_DATA__,
                window.__APP_STATE__,
                window.__STORE__,
                window.pageData,
              ];

              function deepSearch(obj, depth) {
                if (!obj || typeof obj !== 'object' || depth > 8) return;
                if (Array.isArray(obj)) {
                  for (var i = 0; i < Math.min(obj.length, 20); i++) deepSearch(obj[i], depth + 1);
                  return;
                }
                if (!result.feedId && obj.feedId) result.feedId = String(obj.feedId);
                if (!result.feedId && obj.feed_id) result.feedId = String(obj.feed_id);
                if (!result.objectId && obj.objectId) result.objectId = String(obj.objectId);
                if (!result.objectId && obj.object_id) result.objectId = String(obj.object_id);
                if (!result.title && obj.title && typeof obj.title === 'string' && obj.title.length > 1) result.title = obj.title;
                if (!result.title && obj.object_desc && typeof obj.object_desc === 'string') result.title = obj.object_desc;
                if (obj.nickname && !result.author) result.author = { name: String(obj.nickname), avatar: '' };
                if (obj.avatar && result.author && !result.author.avatar) result.author.avatar = String(obj.avatar);
                if (obj.head_img_url && result.author && !result.author.avatar) result.author.avatar = String(obj.head_img_url);
                if (!result.poster && obj.coverUrl) result.poster = String(obj.coverUrl);
                if (!result.poster && obj.cover_url) result.poster = String(obj.cover_url);
                if (!result.poster && obj.thumbUrl) result.poster = String(obj.thumbUrl);
                if (!result.poster && obj.thumb_url) result.poster = String(obj.thumb_url);
                if (!result.videoUrl && obj.videoUrl) result.videoUrl = String(obj.videoUrl);
                if (!result.videoUrl && obj.video_url) result.videoUrl = String(obj.video_url);
                if (!result.videoUrl && obj.media_url) result.videoUrl = String(obj.media_url);
                if (!result.videoUrl && obj.url && typeof obj.url === 'string' && /\\.mp4/.test(obj.url)) result.videoUrl = String(obj.url);
                if (!result.duration && obj.duration) result.duration = Number(obj.duration) || 0;
                if (!result.duration && obj.videoPlayLen) result.duration = Number(obj.videoPlayLen) || 0;
                if (!result.width && obj.width) result.width = Number(obj.width) || 0;
                if (!result.height && obj.height) result.height = Number(obj.height) || 0;

                var keys = Object.keys(obj);
                for (var k = 0; k < Math.min(keys.length, 30); k++) {
                  try { deepSearch(obj[keys[k]], depth + 1); } catch(e) {}
                }
              }

              for (var i = 0; i < stateCandidates.length; i++) {
                if (stateCandidates[i]) deepSearch(stateCandidates[i], 0);
              }

              var scripts = document.querySelectorAll('script:not([src])');
              for (var s = 0; s < scripts.length; s++) {
                var text = scripts[s].textContent || '';
                if (text.length < 100 || text.length > 500000) continue;
                var jsonMatch = text.match(/(?:window\\.__\\w+__|window\\.\\w+Data)\\s*=\\s*({[\\s\\S]*?});\\s*\\n/);
                if (!jsonMatch) jsonMatch = text.match(/(?:window\\.__\\w+__|window\\.\\w+Data)\\s*=\\s*(\\{[\\s\\S]*?\\});/);
                if (jsonMatch) {
                  try { deepSearch(JSON.parse(jsonMatch[1]), 0); } catch(e) {}
                }
                if (!result.feedId && /feedId|feed_id|objectId/.test(text)) {
                  var feeds = text.match(/["'](?:feedId|feed_id|objectId)["']\\s*:\\s*["']([^"']+)["']/);
                  if (feeds) {
                    result.feedId = result.feedId || feeds[1];
                    result.objectId = result.objectId || feeds[1];
                  }
                }
              }

              return result;
            })();
            """;

    private static final String EXTRACT_VIDEO_SCRIPT = """
            (function() {
              var result = { videos: [], title: '', poster: '', description: '', author: null };

              try {
                var ogTitle = document.querySelector('meta[property="og:title"], meta[name="og:title"]');
                if (ogTitle) result.title = (ogTitle.content || '').trim();
                var ogDesc = document.querySelector('meta[property="og:description"], meta[name="og:description"], meta[name="description"]');
                if (ogDesc) result.description = (ogDesc.content || '').trim();
                var ogImage = document.querySelector('meta[property="og:image"], meta[name="og:image"]');
                if (ogImage) result.poster = (ogImage.content || '').trim();
              } catch(e) {}

              function scanVideos(doc) {
                var videoEls = doc.querySelectorAll('video');
                videoEls.forEach(function(v) {
                  var srcList = [];
                  v.querySelectorAll('source').forEach(function(s) {
                    if (s.src) srcList.push(s.src);
                    var ds = s.getAttribute('data-src') || s.getAttribute('data-original') || s.getAttribute('data-url');
                    if (ds) srcList.push(ds);
                  });
                  var ds = v.getAttribute('data-src') || v.getAttribute('data-original') || v.getAttribute('data-url');
                  if (ds) srcList.push(ds);

                  var src = v.currentSrc || v.src || '';
                  result.videos.push({
                    src: src,
                    currentSrc: v.currentSrc || '',
                    sources: srcList,
                    poster: v.poster || '',
                    duration: v.duration || 0,
                    currentTime: v.currentTime || 0,
                    paused: v.paused,
                    muted: v.muted,
                    readyState: v.readyState,
                    width: v.videoWidth || 0,
                    height: v.videoHeight || 0,
                  });
                });

                try {
                  doc.querySelectorAll('iframe').forEach(function(iframe) {
                    try {
                      var iframeDoc = iframe.contentDocument || iframe.contentWindow.document;
                      if (iframeDoc) scanVideos(iframeDoc);
                    } catch(e) {}
                  });
                } catch(e) {}
              }

              scanVideos(document);

              var fullTitle = document.title || '';
              result.title = result.title || fullTitle
                .replace(/\\s*[-\\u2013\\u2014\\u2014|]\\s*\\u5fae\\u4fe1\\u89c6\\u9891\\u53f7.*$/, '')
                .replace(/\\s*[-\\u2013\\u2014\\u2014|]\\s*\\u89c6\\u9891\\u53f7.*$/, '')
                .replace(/\\s*[-\\u2013\\u2014\\u2014|]\\s*WeChat.*$/i, '')
                .trim();

              try {
                var authorEl = document.querySelector('[class*="author"], [class*="nickname"], [class*="finder-name"], [class*="channel-name"], [class*="publisher-name"], [data-name]');
                if (authorEl) {
                  result.author = { name: authorEl.textContent.trim(), avatar: '' };
                }
                var avatarEl = document.querySelector('[class*="avatar"] img, img[class*="avatar"], [class*="head-img"] img');
                if (avatarEl && result.author) {
                  result.author.avatar = avatarEl.src || '';
                }
              } catch(e) {}

              return result;
            })();
            """;

    // ========================================================================
    // Constants
    // ========================================================================

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final List<String> VIDEO_URL_FIELDS = List.of(
            "url", "video_url", "play_url", "media_url", "thumb_url",
            "hls_url", "mp4_url", "source_url", "download_url",
            "videoUrl", "playUrl", "mediaUrl", "thumbUrl", "hlsUrl"
    );

    private static final Pattern BR_PATTERN = Pattern.compile("[?&]br=(\\d+)");
    private static final Pattern RES_PATTERN = Pattern.compile("[^a-zA-Z](\\d{3,4})p?[^a-zA-Z]");

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient;

    public WeixinScraper() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public boolean supports(String url) {
        return WeixinUrlParser.isValidWeixinUrl(url);
    }

    @Override
    public boolean needsBrowser() {
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException {
        int timeout = options != null && options.containsKey("timeout")
                ? (int) options.get("timeout") : 60000;

        // Validate URL
        if (!WeixinUrlParser.isValidWeixinUrl(url)) {
            throw new IOException("Invalid WeChat Channels URL: " + url);
        }

        // Create browser context
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setViewportSize(1280, 720)
                .setUserAgent(USER_AGENT)
                .setLocale("zh-CN"));

        Page page;
        try {
            // Add stealth script
            context.addInitScript(STEALTH_SCRIPT);
            page = context.newPage();

            // Thread-safe collections for intercepted data
            List<String> capturedUrls = Collections.synchronizedList(new ArrayList<>());
            List<Response> capturedJsonResponses = Collections.synchronizedList(new ArrayList<>());

            // ---- Request interception ----
            page.onRequest(request -> {
                String u = request.url();
                if (u.matches(".*\\.(mp4|m3u8).*") || u.contains("videoplayback")
                        || u.contains("finder.video") || u.contains("sns.video")
                        || u.contains("wxapp") || u.contains("weixin")
                        || u.matches(".*video\\.qq\\.com.*\\.mp4.*") || u.contains("szdownload")) {
                    capturedUrls.add(u);
                }
            });

            // ---- Response interception ----
            page.onResponse(response -> {
                String u = response.url();
                String ct = response.headers().getOrDefault("content-type", "");

                // Collect video content
                if ((ct.contains("video/") || ct.contains("audio/")) && !ct.contains("image/")) {
                    capturedUrls.add(u);
                }
                if (u.matches(".*\\.(mp4|m3u8).*") && !ct.contains("image/")) {
                    capturedUrls.add(u);
                }

                // Collect JSON API responses for later processing
                if (ct.contains("json")
                        && (u.contains("finder") || u.contains("feed")
                        || u.contains("mmfinder") || u.contains("channels.weixin"))) {
                    capturedJsonResponses.add(response);
                }
            });

            // ---- Set cookies ----
            boolean hasCookies = false;
            if (options != null && options.containsKey("cookies")) {
                List<Map<String, String>> cookieMaps = (List<Map<String, String>>) options.get("cookies");
                if (cookieMaps != null && !cookieMaps.isEmpty()) {
                    hasCookies = true;
                    List<com.microsoft.playwright.options.Cookie> pwCookies = cookieMaps.stream()
                            .map(m -> new com.microsoft.playwright.options.Cookie(
                                    m.get("name"), m.get("value"))
                                    .setDomain(m.getOrDefault("domain", ".qq.com"))
                                    .setPath(m.getOrDefault("path", "/")))
                            .collect(Collectors.toList());
                    try {
                        context.addCookies(pwCookies);
                        String names = pwCookies.stream()
                                .map(c -> c.name).collect(Collectors.joining(", "));
                        log.info("[weixin-scraper] Cookies set: {} items ({})", pwCookies.size(), names);
                    } catch (Exception e) {
                        log.warn("[weixin-scraper] Cookie setting failed: {}", e.getMessage());
                    }
                }
            }

            // ---- 1. Navigate ----
            log.info("[weixin-scraper] Navigating: {}", url);
            String finalUrl = url;
            try {
                page.navigate(url, new Page.NavigateOptions()
                        .setTimeout(timeout)
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
                safeWait(page, 1500, "initial wait");
                finalUrl = page.url();
                log.info("[weixin-scraper] Final URL: {}", finalUrl);
            } catch (Exception navErr) {
                finalUrl = page.url();
                log.info("[weixin-scraper] Navigation done (may have timed out): {}", finalUrl);
            }

            // ---- FAST PATH: network already captured video URLs ----
            List<String> earlyVideoUrls = capturedUrls.stream()
                    .filter(u -> classifyUrl(u) != null)
                    .collect(Collectors.toList());

            if (!earlyVideoUrls.isEmpty()) {
                log.info("[weixin-scraper] Fast path: network intercepted {} video URLs", earlyVideoUrls.size());

                String quickTitle = safeEvalString(page,
                        "(function(){ return document.title || ''; })()", "quick title");
                if (quickTitle == null) quickTitle = "";

                Map<String, List<UrlEntry>> earlyBuckets = new HashMap<>();
                earlyBuckets.put("combined", new ArrayList<>());
                earlyBuckets.put("video", new ArrayList<>());
                earlyBuckets.put("audio", new ArrayList<>());

                Set<String> earlySeen = new HashSet<>();
                for (String u : earlyVideoUrls) {
                    if (earlySeen.contains(u)) continue;
                    earlySeen.add(u);
                    String type = classifyUrl(u);
                    if (type == null) continue;
                    int br = extractBitrate(u);
                    earlyBuckets.get(type).add(new UrlEntry(u, type, br, formatBitrate(br)));
                }

                DownloadLinks earlyLinks = buildDownloadLinks(earlyBuckets);
                String clean = cleanTitle(quickTitle);

                return VideoInfoResponse.builder()
                        .title(clean.isEmpty() ? "未知标题" : clean)
                        .url(finalUrl != null ? finalUrl : url)
                        .description("")
                        .poster("")
                        .duration(0)
                        .width(0)
                        .height(0)
                        .downloadLinks(earlyLinks)
                        .platform("weixin")
                        .postType("video")
                        .build();
            }

            // ---- SLOW PATH: wait more ----
            safeWait(page, 2000, "JS render wait");

            // ---- 2. Login state detection ----
            Map<String, Object> loginCheck = safeEvalMap(page, CHECK_LOGIN_STATE, "login check");
            boolean hasUserElements = loginCheck != null
                    && (Boolean.TRUE.equals(loginCheck.get("hasUserAvatar"))
                    || Boolean.TRUE.equals(loginCheck.get("hasNickname")));
            boolean isLoggedIn = hasUserElements || hasCookies;

            log.info("[weixin-scraper] Login state: userElements={}, cookies={}, isLoggedIn={}",
                    hasUserElements, hasCookies, isLoggedIn);

            // ---- 3. Dismiss overlays + extract JS state ----
            safeEval(page, DISMISS_SCRIPT, "dismiss overlays");
            try {
                page.keyboard().press("Escape");
            } catch (Exception ignored) {
                // ok
            }

            Map<String, Object> stateData = safeEvalMap(page, EXTRACT_STATE_SCRIPT, "extract JS state");
            String feedId = null;
            String stateTitle = null;
            String stateVideoUrl = null;
            if (stateData != null) {
                String sFeedId = (String) stateData.get("feedId");
                String sObjectId = (String) stateData.get("objectId");
                feedId = sFeedId != null ? sFeedId : sObjectId;
                stateTitle = (String) stateData.get("title");
                stateVideoUrl = (String) stateData.get("videoUrl");
            }
            if (feedId == null) {
                feedId = WeixinUrlParser.extractFeedId(finalUrl != null ? finalUrl : url);
            }

            log.info("[weixin-scraper] JS state: feedId={}, title={}, videoUrl={}",
                    feedId != null ? feedId : "none",
                    stateTitle != null ? stateTitle.substring(0, Math.min(30, stateTitle.length())) : "(none)",
                    stateVideoUrl != null ? "yes" : "no");

            // ---- 4. Try internal API if feedId + cookies available ----
            FinderApiResult apiData = null;
            String cookieStrForApi = null;
            if (options != null && options.containsKey("cookies")) {
                List<Map<String, String>> cookieMaps =
                        (List<Map<String, String>>) options.get("cookies");
                if (cookieMaps != null && !cookieMaps.isEmpty()) {
                    cookieStrForApi = cookieMaps.stream()
                            .map(m -> m.get("name") + "=" + m.get("value"))
                            .collect(Collectors.joining("; "));
                }
            }

            if (feedId != null && isLoggedIn && cookieStrForApi != null) {
                log.info("[weixin-scraper] Trying API: feedId={}", feedId);
                apiData = fetchFinderFeedInfo(feedId, cookieStrForApi);
                if (apiData != null && apiData.videoUrl != null && !apiData.videoUrl.isEmpty()) {
                    log.info("[weixin-scraper] API success: videoUrl=yes");
                }
            }

            boolean hasVideoFromApi = apiData != null
                    && apiData.videoUrl != null && !apiData.videoUrl.isEmpty();

            // ---- 5. Trigger video playback (only if needed) ----
            if (!hasVideoFromApi && (stateVideoUrl == null || stateVideoUrl.isEmpty())) {
                try {
                    ElementHandle videoEl = page.querySelector("video");
                    if (videoEl != null) {
                        videoEl.click(new ElementHandle.ClickOptions().setTimeout(2000));
                    } else {
                        ElementHandle playBtn = page.querySelector(
                                "[class*=\"play\"], [class*=\"Play\"], [aria-label*=\"播放\"]");
                        if (playBtn != null) {
                            playBtn.click(new ElementHandle.ClickOptions().setTimeout(2000));
                        } else {
                            page.mouse().click(640, 400);
                        }
                    }
                } catch (Exception ignored) {
                    // ok
                }
                safeWait(page, 3000, "wait for playback");
                try {
                    page.waitForFunction(
                            "() => { var v = document.querySelector('video'); return v && v.readyState >= 1; }",
                            new Page.WaitForFunctionOptions().setTimeout(3000));
                } catch (Exception ignored) {
                    // ok
                }
            }

            // ---- 6. Extract video elements + JSON responses ----
            Map<String, Object> videoData = safeEvalMap(page, EXTRACT_VIDEO_SCRIPT, "extract video elements");

            List<String> jsonVideoUrls = new ArrayList<>();
            for (Response resp : capturedJsonResponses) {
                try {
                    byte[] bodyBytes = resp.body();
                    String text = new String(bodyBytes, StandardCharsets.UTF_8);
                    if (text.length() >= 100000) continue;
                    String truncated = text.length() > 20000 ? text.substring(0, 20000) : text;

                    // Extract mp4 URLs from raw text
                    Pattern mp4Pattern = Pattern.compile(
                            "https?://[^\"'\\s<>]*\\.mp4[^\"'\\s<>]*", Pattern.CASE_INSENSITIVE);
                    Matcher mp4Matcher = mp4Pattern.matcher(truncated);
                    while (mp4Matcher.find()) {
                        jsonVideoUrls.add(mp4Matcher.group());
                    }

                    // Extract finder.video.qq.com URLs
                    Pattern finderPattern = Pattern.compile(
                            "https?://finder\\.video\\.qq\\.com[^\"'\\s<>]*", Pattern.CASE_INSENSITIVE);
                    Matcher finderMatcher = finderPattern.matcher(truncated);
                    while (finderMatcher.find()) {
                        jsonVideoUrls.add(finderMatcher.group());
                    }

                    // Parse JSON and search recursively
                    try {
                        JsonNode json = objectMapper.readTree(text);
                        findVideoUrlsInJson(json, jsonVideoUrls);
                    } catch (Exception ignored) {
                        // not JSON or parse error
                    }
                } catch (Exception ignored) {
                    // body read error
                }
            }

            // ---- 7. Collect all URLs ----
            List<String> domSources = new ArrayList<>();
            if (videoData != null) {
                Object videosObj = videoData.get("videos");
                if (videosObj instanceof List) {
                    List<Map<String, Object>> videos = (List<Map<String, Object>>) videosObj;
                    for (Map<String, Object> v : videos) {
                        String src = (String) v.get("src");
                        if (src != null && src.startsWith("http")) domSources.add(src);
                        String currentSrc = (String) v.get("currentSrc");
                        if (currentSrc != null && currentSrc.startsWith("http")) domSources.add(currentSrc);
                        Object sourcesObj = v.get("sources");
                        if (sourcesObj instanceof List) {
                            List<String> sources = (List<String>) sourcesObj;
                            for (String s : sources) {
                                if (s != null && s.startsWith("http")) domSources.add(s);
                            }
                        }
                    }
                }
            }

            Set<String> allRawUrls = new LinkedHashSet<>();
            if (apiData != null && apiData.videoUrl != null && !apiData.videoUrl.isEmpty()) {
                allRawUrls.add(apiData.videoUrl);
            }
            if (stateVideoUrl != null && !stateVideoUrl.isEmpty()) {
                allRawUrls.add(stateVideoUrl);
            }
            allRawUrls.addAll(capturedUrls);
            allRawUrls.addAll(domSources);
            allRawUrls.addAll(jsonVideoUrls);

            // ---- 8. Classify + pick best per category ----
            Map<String, List<UrlEntry>> buckets = new HashMap<>();
            buckets.put("combined", new ArrayList<>());
            buckets.put("video", new ArrayList<>());
            buckets.put("audio", new ArrayList<>());

            Set<String> seenUrls = new HashSet<>();
            for (String rawUrl : allRawUrls) {
                if (seenUrls.contains(rawUrl)) continue;
                String type = classifyUrl(rawUrl);
                if (type == null) continue;
                seenUrls.add(rawUrl);

                int br = extractBitrate(rawUrl);
                buckets.get(type).add(new UrlEntry(rawUrl, type, br, formatBitrate(br)));
            }

            DownloadLinks downloadLinks = buildDownloadLinks(buckets);

            log.info("[weixin-scraper] Video links: combined={}, video={}, audio={}, network={}, json={}",
                    downloadLinks.getCombined() != null ? "1" : "0",
                    downloadLinks.getVideo() != null ? "1" : "0",
                    downloadLinks.getAudio() != null ? "1" : "0",
                    capturedUrls.size(), jsonVideoUrls.size());

            // ---- 9. Build result ----
            boolean hasVideoLinks = downloadLinks.getCombined() != null
                    || downloadLinks.getVideo() != null
                    || downloadLinks.getAudio() != null;

            // Merge from all data sources: priority API > JS state > DOM
            String mergedTitle = "";
            if (apiData != null && apiData.title != null && !apiData.title.isEmpty()) {
                mergedTitle = apiData.title;
            } else if (stateTitle != null && !stateTitle.isEmpty()) {
                mergedTitle = stateTitle;
            } else if (videoData != null) {
                Object vTitle = videoData.get("title");
                if (vTitle instanceof String) mergedTitle = (String) vTitle;
            }
            if (mergedTitle.isEmpty()) mergedTitle = "未知标题";

            Author mergedAuthor = null;
            if (apiData != null && apiData.author != null
                    && apiData.author.getName() != null && !apiData.author.getName().isEmpty()) {
                mergedAuthor = apiData.author;
            } else if (stateData != null) {
                Object authorObj = stateData.get("author");
                if (authorObj instanceof Map) {
                    Map<String, Object> authorMap = (Map<String, Object>) authorObj;
                    String name = (String) authorMap.get("name");
                    String avatar = (String) authorMap.get("avatar");
                    if (name != null && !name.isEmpty()) {
                        mergedAuthor = Author.builder()
                                .name(name).avatar(avatar != null ? avatar : "").build();
                    }
                }
            }
            if (mergedAuthor == null && videoData != null) {
                Object authorObj = videoData.get("author");
                if (authorObj instanceof Map) {
                    Map<String, Object> authorMap = (Map<String, Object>) authorObj;
                    String name = (String) authorMap.get("name");
                    String avatar = (String) authorMap.get("avatar");
                    if (name != null && !name.isEmpty()) {
                        mergedAuthor = Author.builder()
                                .name(name).avatar(avatar != null ? avatar : "").build();
                    }
                }
            }

            String mergedPoster = "";
            if (apiData != null && apiData.poster != null && !apiData.poster.isEmpty()) {
                mergedPoster = apiData.poster;
            } else if (stateData != null) {
                Object p = stateData.get("poster");
                if (p instanceof String) mergedPoster = (String) p;
            } else if (videoData != null) {
                Object p = videoData.get("poster");
                if (p instanceof String) mergedPoster = (String) p;
            }

            int mergedDuration = 0;
            if (apiData != null && apiData.duration > 0) {
                mergedDuration = apiData.duration;
            } else if (stateData != null) {
                Object d = stateData.get("duration");
                if (d instanceof Number) mergedDuration = ((Number) d).intValue();
            }

            int mergedWidth = 0;
            if (apiData != null && apiData.width > 0) {
                mergedWidth = apiData.width;
            } else if (stateData != null) {
                Object w = stateData.get("width");
                if (w instanceof Number) mergedWidth = ((Number) w).intValue();
            }

            int mergedHeight = 0;
            if (apiData != null && apiData.height > 0) {
                mergedHeight = apiData.height;
            } else if (stateData != null) {
                Object h = stateData.get("height");
                if (h instanceof Number) mergedHeight = ((Number) h).intValue();
            }

            String description = "";
            if (videoData != null) {
                Object d = videoData.get("description");
                if (d instanceof String) description = (String) d;
            } else if (stateData != null) {
                Object d = stateData.get("description");
                if (d instanceof String) description = (String) d;
            }

            // Not logged in and no video links
            if (!isLoggedIn && !hasVideoLinks) {
                description = "[未登录] 需要配置微信登录态才能获取视频下载链接。"
                        + "请在浏览器中访问 https://channels.weixin.qq.com 扫码登录，"
                        + "然后从浏览器 DevTools → Application → Cookies 提取 cookie。"
                        + (description.isEmpty() ? "" : "\n\n页面信息: " + description);
            }

            if (!hasVideoLinks && isLoggedIn) {
                log.warn("[weixin-scraper] Logged in but no video links found "
                        + "- page structure may have changed");
            }

            return VideoInfoResponse.builder()
                    .title(mergedTitle)
                    .url(finalUrl != null ? finalUrl : url)
                    .description(description)
                    .poster(mergedPoster)
                    .duration(mergedDuration)
                    .width(mergedWidth)
                    .height(mergedHeight)
                    .downloadLinks(downloadLinks)
                    .platform("weixin")
                    .postType("video")
                    .author(mergedAuthor)
                    .build();

        } catch (Exception err) {
            log.error("[weixin-scraper] Exception: {}", err.getMessage(), err);
            throw new IOException("视频号页面解析失败，请稍后重试", err);
        } finally {
            try {
                context.close();
            } catch (Exception ignored) {
                // ok
            }
        }
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    private void safeWait(Page page, int ms, String label) {
        try {
            page.waitForTimeout(ms);
        } catch (Exception e) {
            log.debug("[weixin-scraper] {} wait error: {}", label, e.getMessage());
        }
    }

    private Object safeEval(Page page, String script, String label) {
        try {
            return page.evaluate(script);
        } catch (Exception e) {
            log.debug("[weixin-scraper] {} eval error: {}", label, e.getMessage());
            return null;
        }
    }

    private String safeEvalString(Page page, String script, String label) {
        try {
            Object result = page.evaluate(script);
            return result instanceof String ? (String) result : null;
        } catch (Exception e) {
            log.debug("[weixin-scraper] {} eval error: {}", label, e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> safeEvalMap(Page page, String script, String label) {
        try {
            Object result = page.evaluate(script);
            if (result instanceof Map) {
                return (Map<String, Object>) result;
            }
            return null;
        } catch (Exception e) {
            log.debug("[weixin-scraper] {} eval error: {}", label, e.getMessage());
            return null;
        }
    }

    private String cleanTitle(String title) {
        if (title == null) return "";
        return title
                .replaceAll("\\s*[-–—|]\\s*微信视频号.*$", "")
                .replaceAll("\\s*[-–—|]\\s*视频号.*$", "")
                .replaceAll("\\s*[-–—|]\\s*WeChat.*$", "")
                .trim();
    }

    // ========================================================================
    // URL Classification (port of classifyUrl from JS)
    // ========================================================================

    static String classifyUrl(String url) {
        if (url == null || !url.startsWith("http")) return null;

        String lower = url.toLowerCase();

        // Filter static resources
        if (lower.matches(".*\\.(js|css|svg|png|jpg|jpeg|webp|ico|woff2?|gif|bmp)(\\?|$).*")
                && !lower.contains("video") && !lower.contains("mp4")
                && !lower.contains("m3u8") && !lower.contains("media")) {
            return null;
        }

        // Filter image URLs (picformat, thumb_url, cover_url)
        if (lower.contains("picformat=") || lower.contains("wxampicformat=")
                || lower.contains("thumb_url") || lower.contains("cover_url")) {
            return null;
        }

        // WeChat CDN video
        if (lower.contains("finder.video.qq.com") || lower.contains("sns.video.qq.com")
                || lower.contains("sns.qzone.qq.com")) {
            if (lower.contains(".mp4") || lower.contains("m3u8") || lower.contains("videoplayback")) {
                return "combined";
            }
            if (lower.contains("/video/") || lower.contains("/finder/")) {
                return "video";
            }
        }

        // QQ/WeChat CDN
        if (lower.contains("wxapp.tc.qq.com") || lower.contains("vweixinf.tc.qq.com")
                || lower.matches(".*weixin\\..*video.*") || lower.contains("szdownload.weixin.qq.com")) {
            if (lower.contains(".mp4") || lower.contains("m3u8")) {
                return "combined";
            }
        }

        // Tencent Video CDN
        if ((lower.contains("video.qq.com") || lower.matches(".*\\.video\\.qq\\.com.*")
                || lower.matches(".*\\.videodd\\.qq\\.com.*"))
                && (lower.contains(".mp4") || lower.contains("m3u8"))) {
            return "combined";
        }

        // Audio only
        if (lower.contains("media-audio")
                || (lower.contains("audio") && lower.contains("track"))
                || lower.contains("/audio/")) {
            return "audio";
        }

        // Video only
        if (lower.contains("media-video")
                || (lower.contains("video") && lower.contains("track"))) {
            return "video";
        }

        // General mp4/m3u8
        if (lower.contains(".mp4") || lower.contains("m3u8") || lower.contains("video")) {
            return "combined";
        }

        return null;
    }

    // ========================================================================
    // Bitrate extraction
    // ========================================================================

    static int extractBitrate(String url) {
        try {
            Matcher brMatcher = BR_PATTERN.matcher(url);
            if (brMatcher.find()) {
                return Integer.parseInt(brMatcher.group(1));
            }

            // Try to infer from resolution numbers in path
            Matcher resMatcher = RES_PATTERN.matcher(url);
            if (resMatcher.find()) {
                int res = Integer.parseInt(resMatcher.group(1));
                if (res >= 360 && res <= 4320) {
                    return res * 10; // approximate bitrate
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        return 0;
    }

    static String formatBitrate(int br) {
        if (br >= 1000000) return String.format("%.1f Mbps", br / 1000000.0);
        if (br >= 1000) return String.format("%.1f Kbps", br / 1000.0);
        if (br > 0) return br + " bps";
        return null;
    }

    static UrlEntry pickBest(List<UrlEntry> links) {
        if (links == null || links.isEmpty()) return null;
        links.sort((a, b) -> b.br - a.br);
        return links.get(0);
    }

    private DownloadLinks buildDownloadLinks(Map<String, List<UrlEntry>> buckets) {
        UrlEntry bestCombined = pickBest(buckets.get("combined"));
        UrlEntry bestVideo = pickBest(buckets.get("video"));
        UrlEntry bestAudio = pickBest(buckets.get("audio"));

        DownloadLink combinedLink = bestCombined != null
                ? DownloadLink.builder().url(bestCombined.url).type(bestCombined.type)
                .quality(bestCombined.quality).build()
                : null;
        DownloadLink videoLink = bestVideo != null
                ? DownloadLink.builder().url(bestVideo.url).type(bestVideo.type)
                .quality(bestVideo.quality).build()
                : null;
        DownloadLink audioLink = bestAudio != null
                ? DownloadLink.builder().url(bestAudio.url).type(bestAudio.type)
                .quality(bestAudio.quality).build()
                : null;

        return DownloadLinks.builder()
                .combined(combinedLink)
                .video(videoLink)
                .audio(audioLink)
                .build();
    }

    // ========================================================================
    // WeChat Internal API calls
    // ========================================================================

    private FinderApiResult fetchFinderFeedInfo(String feedId, String cookieStr) {
        List<String> endpoints = Arrays.asList(
                "https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/helper/helper_finder_feed_info?feed_id="
                        + feedId,
                "https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/helper/helper_feed_info?feed_id="
                        + feedId
        );

        for (String apiUrl : endpoints) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(apiUrl))
                        .header("Referer", "https://channels.weixin.qq.com/")
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/json, text/plain, */*")
                        .header("Cookie", cookieStr)
                        .timeout(Duration.ofSeconds(15))
                        .GET()
                        .build();

                HttpResponse<String> response = httpClient.send(request,
                        HttpResponse.BodyHandlers.ofString());
                String data = response.body();

                JsonNode json = objectMapper.readTree(data);
                int errcode = json.has("errcode") ? json.get("errcode").asInt(-1) : -999;
                int ret = json.has("ret") ? json.get("ret").asInt(-999) : -999;
                int code = json.has("code") ? json.get("code").asInt(-999) : -999;
                int baseRet = -999;
                if (json.has("base_resp") && json.get("base_resp").has("ret")) {
                    baseRet = json.get("base_resp").get("ret").asInt(-999);
                }

                String apiPath = apiUrl.contains("?")
                        ? apiUrl.substring(0, apiUrl.indexOf("?")) : apiUrl;
                log.info("[weixin-scraper] API response: {} code={}, ret={}, hasData={}",
                        apiPath, errcode, ret, json.has("data"));

                if (errcode == 0 || ret == 0 || code == 0 || baseRet == 0) {
                    return parseFinderApiResponse(json);
                } else if (json.has("data")) {
                    return parseFinderApiResponse(json);
                }
            } catch (Exception e) {
                log.warn("[weixin-scraper] API request failed: {} - {}",
                        apiUrl, e.getMessage());
            }
        }

        return null;
    }

    private FinderApiResult parseFinderApiResponse(JsonNode json) {
        try {
            JsonNode data = json.has("data") ? json.get("data") : json;
            JsonNode feed = data.has("feed") ? data.get("feed")
                    : data.has("object") ? data.get("object")
                    : data.has("finder_object") ? data.get("finder_object")
                    : data;
            JsonNode media = feed.has("media") ? feed.get("media")
                    : feed.has("video") ? feed.get("video")
                    : feed;

            // Extract video URL
            String videoUrl = "";
            if (feed.has("media") && feed.get("media").isArray()
                    && feed.get("media").size() > 0) {
                JsonNode mv = feed.get("media").get(0);
                if (mv.has("url")) videoUrl = mv.get("url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && mv.has("video_url"))
                    videoUrl = mv.get("video_url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && mv.has("play_url"))
                    videoUrl = mv.get("play_url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && mv.has("thumb_url"))
                    videoUrl = mv.get("thumb_url").asText();
            }
            if (videoUrl == null || videoUrl.isEmpty()) {
                if (media.has("url")) videoUrl = media.get("url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && media.has("video_url"))
                    videoUrl = media.get("video_url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && media.has("play_url"))
                    videoUrl = media.get("play_url").asText();
                if ((videoUrl == null || videoUrl.isEmpty()) && media.has("media_url"))
                    videoUrl = media.get("media_url").asText();
            }

            // Poster
            String poster = "";
            if (feed.has("cover_url")) poster = feed.get("cover_url").asText();
            if ((poster == null || poster.isEmpty()) && feed.has("coverUrl"))
                poster = feed.get("coverUrl").asText();
            if ((poster == null || poster.isEmpty()) && feed.has("thumb_url"))
                poster = feed.get("thumb_url").asText();

            if (feed.has("media") && feed.get("media").isArray()
                    && feed.get("media").size() > 0) {
                JsonNode mv = feed.get("media").get(0);
                if ((poster == null || poster.isEmpty()) && mv.has("cover_url"))
                    poster = mv.get("cover_url").asText();
                if ((poster == null || poster.isEmpty()) && mv.has("thumb_url"))
                    poster = mv.get("thumb_url").asText();

                // Dimensions from media
                if (mv.has("width")) ((ObjectNode) feed).set("width", mv.get("width"));
                if (mv.has("height")) ((ObjectNode) feed).set("height", mv.get("height"));
            }

            int width = feed.has("width") ? feed.get("width").asInt() : 0;
            int height = feed.has("height") ? feed.get("height").asInt() : 0;

            // Author
            String nickname = "";
            if (feed.has("nickname")) nickname = feed.get("nickname").asText();
            if ((nickname == null || nickname.isEmpty()) && feed.has("finder_info")
                    && feed.get("finder_info").has("nickname")) {
                nickname = feed.get("finder_info").get("nickname").asText();
            }
            String headImgUrl = "";
            if (feed.has("head_img_url")) headImgUrl = feed.get("head_img_url").asText();
            if ((headImgUrl == null || headImgUrl.isEmpty()) && feed.has("finder_info")
                    && feed.get("finder_info").has("head_img_url")) {
                headImgUrl = feed.get("finder_info").get("head_img_url").asText();
            }

            Author author = null;
            if (nickname != null && !nickname.isEmpty()) {
                author = Author.builder()
                        .name(nickname)
                        .avatar(headImgUrl != null ? headImgUrl : "")
                        .build();
            }

            String feedId = feed.has("feed_id") ? feed.get("feed_id").asText()
                    : feed.has("feedId") ? feed.get("feedId").asText()
                    : feed.has("object_id") ? feed.get("object_id").asText()
                    : "";
            String title = feed.has("object_desc") ? feed.get("object_desc").asText()
                    : feed.has("description") ? feed.get("description").asText()
                    : feed.has("title") ? feed.get("title").asText()
                    : "";
            int duration = feed.has("video_play_len") ? feed.get("video_play_len").asInt()
                    : feed.has("duration") ? feed.get("duration").asInt()
                    : feed.has("videoPlayLen") ? feed.get("videoPlayLen").asInt()
                    : 0;

            return new FinderApiResult(
                    feedId, title, author,
                    poster != null ? poster : "",
                    videoUrl != null ? videoUrl : "",
                    duration, width, height);

        } catch (Exception e) {
            log.warn("[weixin-scraper] API response parse error: {}", e.getMessage());
            return null;
        }
    }

    // ========================================================================
    // JSON Recursive Video URL Search
    // ========================================================================

    private void findVideoUrlsInJson(JsonNode node, List<String> results) {
        findVideoUrlsInJson(node, results, 0);
    }

    private void findVideoUrlsInJson(JsonNode node, List<String> results, int depth) {
        if (node == null || depth > 6) return;

        if (node.isArray()) {
            int limit = Math.min(node.size(), 50);
            for (int i = 0; i < limit; i++) {
                findVideoUrlsInJson(node.get(i), results, depth + 1);
            }
            return;
        }

        if (node.isObject()) {
            // Check common video URL fields
            for (String field : VIDEO_URL_FIELDS) {
                JsonNode val = node.get(field);
                if (val != null && val.isTextual()) {
                    String v = val.asText();
                    if (v.startsWith("http")
                            && (v.contains(".mp4") || v.contains("video")
                            || v.contains("finder") || v.contains("m3u8"))) {
                        results.add(v);
                    }
                }
            }

            // Recursively search child objects
            Iterator<String> fieldNames = node.fieldNames();
            int count = 0;
            while (fieldNames.hasNext() && count < 30) {
                String fieldName = fieldNames.next();
                count++;
                try {
                    findVideoUrlsInJson(node.get(fieldName), results, depth + 1);
                } catch (Exception ignored) {
                    // skip
                }
            }
        }
    }

    // ========================================================================
    // Data Classes
    // ========================================================================

    static class UrlEntry {
        final String url;
        final String type;
        final int br;
        final String quality;

        UrlEntry(String url, String type, int br, String quality) {
            this.url = url;
            this.type = type;
            this.br = br;
            this.quality = quality;
        }
    }

    static class FinderApiResult {
        final String feedId;
        final String title;
        final Author author;
        final String poster;
        final String videoUrl;
        final int duration;
        final int width;
        final int height;

        FinderApiResult(String feedId, String title, Author author, String poster,
                        String videoUrl, int duration, int width, int height) {
            this.feedId = feedId;
            this.title = title;
            this.author = author;
            this.poster = poster;
            this.videoUrl = videoUrl;
            this.duration = duration;
            this.width = width;
            this.height = height;
        }
    }
}
