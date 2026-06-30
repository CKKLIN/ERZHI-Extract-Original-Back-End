package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.model.dto.MovieSearchResponse;
import com.example.erzhiextractoriginalbackend.model.dto.MovieSearchResponse.SearchResult;
import com.example.erzhiextractoriginalbackend.model.entity.SearchHistory;
import com.example.erzhiextractoriginalbackend.repository.SearchHistoryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.example.erzhiextractoriginalbackend.util.PlatformUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Multi-source movie/video search service.
 *
 * <p>Search sources (parallel):
 * <ol>
 *   <li>Bilibili API (fastest, domestic)</li>
 *   <li>Bing web search (Playwright, domestic)</li>
 *   <li>YouTube search (Playwright, requires proxy)</li>
 * </ol>
 *
 * <p>Results are deduplicated by URL and sorted by platform priority
 * (bilibili > youtube > web).
 */
@Service
public class MovieSearchService {

    private static final Logger log = LoggerFactory.getLogger(MovieSearchService.class);

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final List<String> PLATFORM_PRIORITY = List.of("bilibili", "youtube", "web");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private PlaywrightService playwrightService;

    @Autowired(required = false)
    private SearchHistoryRepository searchHistoryRepository;

    @Autowired(required = false)
    private HttpServletRequest request;

    public MovieSearchService() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Search across all sources.
     *
     * @param query   the search query
     * @param browser optional Playwright Browser (if null, browser-dependent sources are skipped)
     * @return MovieSearchResponse with aggregated results
     */
    public MovieSearchResponse search(String query, Browser browser) {
        long startTime = System.currentTimeMillis();

        if (query == null || query.trim().isEmpty()) {
            throw new IllegalArgumentException("搜索关键词不能为空");
        }

        query = query.trim();
        log.info("[movie-search] Starting search: {}", query);

        // Cap query length
        final String searchQuery = query.length() > 100 ? query.substring(0, 100) : query;

        int limit = 12;
        int apiTimeout = 8000;
        int browserTimeout = 12000;

        // Execute searches in parallel
        CompletableFuture<List<SearchResult>> biliFuture = CompletableFuture
                .supplyAsync(() -> searchBilibiliApi(searchQuery, limit))
                .orTimeout(apiTimeout, TimeUnit.MILLISECONDS)
                .exceptionally(e -> {
                    log.warn("[movie-search] Bilibili API timed out or failed: {}", e.getMessage());
                    return searchBilibiliFallback(searchQuery, browser, limit);
                });

        CompletableFuture<List<SearchResult>> bingFuture = browser != null
                ? CompletableFuture.supplyAsync(() -> searchBing(searchQuery, browser, 8))
                .orTimeout(browserTimeout, TimeUnit.MILLISECONDS)
                .exceptionally(e -> {
                    log.warn("[movie-search] Bing search failed: {}", e.getMessage());
                    return Collections.emptyList();
                })
                : CompletableFuture.completedFuture(Collections.emptyList());

        CompletableFuture<List<SearchResult>> ytFuture = browser != null
                ? CompletableFuture.supplyAsync(() -> searchYouTube(searchQuery, browser, 8))
                .orTimeout(browserTimeout, TimeUnit.MILLISECONDS)
                .exceptionally(e -> {
                    log.warn("[movie-search] YouTube search failed: {}", e.getMessage());
                    return Collections.emptyList();
                })
                : CompletableFuture.completedFuture(Collections.emptyList());

        // Wait for all to complete
        List<SearchResult> biliResults = biliFuture.join();
        List<SearchResult> bingResults = bingFuture.join();
        List<SearchResult> ytResults = ytFuture.join();

        // Aggregate
        List<SearchResult> allResults = new ArrayList<>();
        allResults.addAll(biliResults);
        allResults.addAll(bingResults);
        allResults.addAll(ytResults);

        // Deduplicate by URL
        List<SearchResult> unique = dedupeByUrl(allResults);

        // Sort by platform priority
        unique.sort((a, b) -> {
            int pa = PLATFORM_PRIORITY.indexOf(a.getPlatform());
            int pb = PLATFORM_PRIORITY.indexOf(b.getPlatform());
            return (pa == -1 ? 99 : pa) - (pb == -1 ? 99 : pb);
        });

        // Build counts
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("bilibili", biliResults.size());
        counts.put("bing", bingResults.size());
        counts.put("youtube", ytResults.size());

        long elapsed = System.currentTimeMillis() - startTime;
        log.info("[movie-search] Complete: {} results (B站:{}, Bing:{}, YT:{}) in {}ms",
                unique.size(), biliResults.size(), bingResults.size(), ytResults.size(), elapsed);

        // Save to search history
        try {
            if (searchHistoryRepository != null) {
                SearchHistory history = SearchHistory.builder()
                        .query(query)
                        .totalResults(unique.size())
                        .bilibiliCount(biliResults.size())
                        .bingCount(bingResults.size())
                        .youtubeCount(ytResults.size())
                        .elapsedMs((int) elapsed)
                        .ipAddress(request != null ? request.getRemoteAddr() : null)
                        .build();
                searchHistoryRepository.save(history);
            }
        } catch (Exception e) {
            log.warn("[movie-search] Failed to save search history: {}", e.getMessage());
        }

        return MovieSearchResponse.builder()
                .query(query)
                .total(unique.size())
                .results(unique)
                .counts(counts)
                .build();
    }

    // ========================================================================
    // 1. Bilibili API Search
    // ========================================================================

    private List<SearchResult> searchBilibiliApi(String query, int limit) {
        try {
            String keyword = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String url = "https://api.bilibili.com/x/web-interface/search/type"
                    + "?search_type=video&keyword=" + keyword + "&page=1&page_size=" + limit;

            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .header("Referer", "https://www.bilibili.com/")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest,
                    HttpResponse.BodyHandlers.ofString());
            String data = response.body();

            if (data == null || data.isEmpty() || !data.startsWith("{")) {
                return Collections.emptyList();
            }

            JsonNode json = objectMapper.readTree(data);
            if (!json.has("code") || json.get("code").asInt() != 0) {
                return Collections.emptyList();
            }
            if (!json.has("data") || !json.get("data").has("result")) {
                return Collections.emptyList();
            }

            JsonNode results = json.get("data").get("result");
            List<SearchResult> items = new ArrayList<>();

            for (JsonNode item : results) {
                String title = item.has("title") ? item.get("title").asText()
                        .replaceAll("<[^>]+>", "") : "";
                String arcurl = item.has("arcurl") ? item.get("arcurl").asText() : "";
                String bvid = item.has("bvid") ? item.get("bvid").asText() : "";
                String urlFinal = arcurl.isEmpty()
                        ? "https://www.bilibili.com/video/" + bvid : arcurl;
                String pic = item.has("pic") ? item.get("pic").asText() : "";
                String thumbnail = pic.startsWith("//") ? "https:" + pic : pic;
                String duration = item.has("duration")
                        ? formatDurationFromJson(item.get("duration")) : "";
                String author = item.has("author") ? item.get("author").asText() : "";
                String description = item.has("description")
                        ? item.get("description").asText() : "";
                if (description.length() > 200) description = description.substring(0, 200);
                String viewCount = item.has("play")
                        ? item.get("play").asText() + " 播放" : "";

                items.add(SearchResult.builder()
                        .title(title)
                        .url(urlFinal)
                        .platform("bilibili")
                        .thumbnail(thumbnail)
                        .duration(duration)
                        .quality("")
                        .source("B站")
                        .author(author)
                        .description(description)
                        .viewCount(viewCount)
                        .build());
            }

            log.info("[movie-search] Bilibili(API): {} results", items.size());
            return items;

        } catch (Exception e) {
            log.warn("[movie-search] Bilibili API error: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<SearchResult> searchBilibiliFallback(String query, Browser browser, int limit) {
        if (browser == null) return Collections.emptyList();

        log.info("[movie-search] Bilibili API failed, falling back to Playwright...");
        BrowserContext context = null;
        try {
            context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1280, 900)
                    .setUserAgent(USER_AGENT)
                    .setLocale("zh-CN"));

            Page page = context.newPage();
            String searchUrl = "https://search.bilibili.com/all?keyword="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&search_type=video";

            page.navigate(searchUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(10000));

            try {
                page.waitForSelector(".video-list-item, .bili-video-card",
                        new Page.WaitForSelectorOptions().setTimeout(6000));
            } catch (Exception ignored) {
                // ok
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> raw = (Map<String, Object>) page.evaluate("""
                    (function() {
                      var items = [];
                      document.querySelectorAll('.bili-video-card, .video-list-item').forEach(function(card) {
                        try {
                          var link = card.querySelector('a[href*="video"]');
                          var img = card.querySelector('img');
                          var titleEl = card.querySelector('.bili-video-card__info--tit, .title');
                          var authorEl = card.querySelector('.bili-video-card__info--author, .up-name');
                          var playEl = card.querySelector('.bili-video-card__stats--item, .play-count');

                          var href = link ? (link.getAttribute('href') || '') : '';
                          var title = titleEl ? (titleEl.textContent || '').trim() : (link ? (link.getAttribute('title') || '') : '');
                          var thumb = img ? (img.getAttribute('src') || img.getAttribute('data-src') || '') : '';
                          var author = authorEl ? (authorEl.textContent || '').trim() : '';
                          var plays = playEl ? (playEl.textContent || '').trim() : '';

                          if (title && href) items.push({ title: title, href: href, thumb: thumb, author: author, plays: plays });
                        } catch(e) {}
                      });
                      return items;
                    })()
                    """);

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rawItems = raw instanceof List
                    ? (List<Map<String, Object>>) raw : Collections.emptyList();

            List<SearchResult> results = new ArrayList<>();
            for (Map<String, Object> item : rawItems) {
                if (results.size() >= limit) break;
                String href = (String) item.get("href");
                String title = (String) item.get("title");
                if (href == null || title == null) continue;

                String fullUrl = href.startsWith("http") ? href : "https:" + href;
                String thumb = (String) item.get("thumb");
                String thumbUrl = (thumb != null && thumb.startsWith("//"))
                        ? "https:" + thumb : (thumb != null ? thumb : "");

                results.add(SearchResult.builder()
                        .title(title)
                        .url(fullUrl)
                        .platform("bilibili")
                        .thumbnail(thumbUrl)
                        .duration("")
                        .quality("")
                        .source("B站")
                        .author((String) item.getOrDefault("author", ""))
                        .description("")
                        .viewCount((String) item.getOrDefault("plays", ""))
                        .build());
            }

            log.info("[movie-search] Bilibili(PW): {} results", results.size());
            return results;

        } catch (Exception e) {
            log.warn("[movie-search] Bilibili PW error: {}", e.getMessage());
            return Collections.emptyList();
        } finally {
            if (context != null) {
                try { context.close(); } catch (Exception ignored) { }
            }
        }
    }

    // ========================================================================
    // 2. Bing Search (Playwright)
    // ========================================================================

    @SuppressWarnings("unchecked")
    private List<SearchResult> searchBing(String query, Browser browser, int limit) {
        if (browser == null) return Collections.emptyList();

        BrowserContext context = null;
        try {
            context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1280, 900)
                    .setUserAgent(USER_AGENT)
                    .setLocale("zh-CN"));

            Page page = context.newPage();
            String searchQuery = query + " 在线观看";
            String searchUrl = "https://cn.bing.com/search?q="
                    + URLEncoder.encode(searchQuery, StandardCharsets.UTF_8)
                    + "&setlang=zh-cn";

            page.navigate(searchUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(10000));

            @SuppressWarnings("unchecked")
            Map<String, Object> raw = (Map<String, Object>) page.evaluate("""
                    (function() {
                      var items = [];
                      document.querySelectorAll('li.b_algo').forEach(function(el) {
                        var a = el.querySelector('h2 a');
                        var s = el.querySelector('.b_caption p, .b_lineclamp2');
                        if (a) items.push({
                          title: (a.textContent || '').trim(),
                          href: a.getAttribute('href') || '',
                          snippet: s ? (s.textContent || '').trim() : '',
                        });
                      });
                      if (items.length === 0) {
                        document.querySelectorAll('#b_results a[href^="http"]').forEach(function(a) {
                          var t = (a.textContent || '').trim();
                          var h = a.getAttribute('href') || '';
                          if (h && !h.includes('bing.com') && t.length > 5) {
                            items.push({ title: t, href: h, snippet: '' });
                          }
                        });
                      }
                      return items;
                    })()
                    """);

            List<Map<String, Object>> rawItems = raw instanceof List
                    ? (List<Map<String, Object>>) raw : Collections.emptyList();

            List<SearchResult> results = new ArrayList<>();
            for (Map<String, Object> item : rawItems) {
                if (results.size() >= limit) break;
                String href = (String) item.get("href");
                String title = (String) item.get("title");
                if (href == null || !href.startsWith("http") || title == null) continue;

                String platformName = detectPlatformName(href);
                String platformKey = "网页".equals(platformName) ? "web" : platformName.toLowerCase();

                results.add(SearchResult.builder()
                        .title(title)
                        .url(href)
                        .platform(platformKey)
                        .thumbnail("")
                        .duration("")
                        .quality("")
                        .source(platformName)
                        .author("")
                        .description((String) item.getOrDefault("snippet", ""))
                        .viewCount("")
                        .build());
            }

            log.info("[movie-search] Bing: {} results", results.size());
            return results;

        } catch (Exception e) {
            log.warn("[movie-search] Bing error: {}", e.getMessage());
            return Collections.emptyList();
        } finally {
            if (context != null) {
                try { context.close(); } catch (Exception ignored) { }
            }
        }
    }

    // ========================================================================
    // 3. YouTube Search (Playwright)
    // ========================================================================

    @SuppressWarnings("unchecked")
    private List<SearchResult> searchYouTube(String query, Browser browser, int limit) {
        if (browser == null) return Collections.emptyList();

        BrowserContext context = null;
        try {
            context = browser.newContext(new Browser.NewContextOptions()
                    .setViewportSize(1280, 900)
                    .setUserAgent(USER_AGENT)
                    .setLocale("zh-CN"));

            Page page = context.newPage();
            String searchUrl = "https://www.youtube.com/results?search_query="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8);

            page.navigate(searchUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(10000));

            try {
                page.waitForSelector("ytd-video-renderer",
                        new Page.WaitForSelectorOptions().setTimeout(6000));
            } catch (Exception ignored) {
                // continue anyway
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> raw = (Map<String, Object>) page.evaluate("""
                    (function() {
                      var items = [];
                      document.querySelectorAll('ytd-video-renderer').forEach(function(v) {
                        try {
                          var titleEl = v.querySelector('#video-title');
                          var thumbEl = v.querySelector('yt-image img, img.yt-core-image');
                          var channelEl = v.querySelector('ytd-channel-name a');
                          var metaSpans = v.querySelectorAll('#metadata-line span');
                          var title = titleEl ? (titleEl.textContent || '').trim() : '';
                          var href = titleEl ? (titleEl.getAttribute('href') || '') : '';
                          var thumb = thumbEl ? (thumbEl.getAttribute('src') || '') : '';
                          var channel = channelEl ? (channelEl.textContent || '').trim() : '';
                          var meta = Array.from(metaSpans).map(function(s) { return s.textContent ? s.textContent.trim() : ''; });
                          var views = meta.find(function(t) { return t.includes('\\u89c2\\u770b') || t.includes('views'); }) || '';
                          if (title && href) items.push({ title: title, href: href, channel: channel, thumb: thumb, views: views });
                        } catch(e) {}
                      });
                      return items;
                    })()
                    """);

            List<Map<String, Object>> rawItems = raw instanceof List
                    ? (List<Map<String, Object>>) raw : Collections.emptyList();

            List<SearchResult> results = new ArrayList<>();
            for (Map<String, Object> item : rawItems) {
                if (results.size() >= limit) break;
                String href = (String) item.get("href");
                String title = (String) item.get("title");
                if (href == null || title == null) continue;

                String fullUrl = href.startsWith("http")
                        ? href : "https://www.youtube.com" + href;

                results.add(SearchResult.builder()
                        .title(title)
                        .url(fullUrl)
                        .platform("youtube")
                        .thumbnail((String) item.getOrDefault("thumb", ""))
                        .duration("")
                        .quality("")
                        .source("YouTube")
                        .author((String) item.getOrDefault("channel", ""))
                        .description("")
                        .viewCount((String) item.getOrDefault("views", ""))
                        .build());
            }

            log.info("[movie-search] YouTube: {} results", results.size());
            return results;

        } catch (Exception e) {
            log.warn("[movie-search] YouTube error: {}", e.getMessage());
            return Collections.emptyList();
        } finally {
            if (context != null) {
                try { context.close(); } catch (Exception ignored) { }
            }
        }
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * Format duration from seconds to "H:MM:SS" or "M:SS" format.
     * Also handles Bilibili's string duration format.
     */
    private String formatDurationFromJson(JsonNode durationNode) {
        if (durationNode == null) return "";
        if (durationNode.isTextual()) {
            return durationNode.asText(); // Bilibili sometimes returns "MM:SS" directly
        }
        if (durationNode.isNumber()) {
            int totalSeconds = durationNode.asInt();
            return formatDuration(totalSeconds);
        }
        return "";
    }

    static String formatDuration(int totalSeconds) {
        if (totalSeconds <= 0) return "";
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    /**
     * Deduplicate search results by URL.
     */
    static List<SearchResult> dedupeByUrl(List<SearchResult> results) {
        Set<String> seen = new HashSet<>();
        List<SearchResult> deduped = new ArrayList<>();
        for (SearchResult r : results) {
            if (r.getUrl() != null && seen.add(r.getUrl())) {
                deduped.add(r);
            }
        }
        return deduped;
    }

    /**
     * Detect platform display name from URL hostname.
     */
    static String detectPlatformName(String url) {
        try {
            String host = PlatformUtils.extractHostname(url);
            if (host == null) return "网页";

            if (host.contains("youtube.com") || host.contains("youtu.be")) return "YouTube";
            if (host.contains("bilibili.com")) return "B站";
            if (host.contains("douyin.com")) return "抖音";
            if (host.contains("xiaohongshu.com")) return "小红书";
            if (host.contains("kuaishou.com")) return "快手";
            if (host.contains("iqiyi.com")) return "爱奇艺";
            if (host.contains("youku.com")) return "优酷";
            if (host.contains("v.qq.com")) return "腾讯视频";
            if (host.contains("mgtv.com")) return "芒果TV";
            if (host.contains("tv.sohu.com")) return "搜狐视频";
            if (host.contains("le.com")) return "乐视";
            if (host.contains("pptv.com")) return "PPTV";
            if (host.contains("acfun.cn")) return "AcFun";
            if (host.contains("vimeo.com")) return "Vimeo";
            if (host.contains("imdb.com")) return "IMDb";
            if (host.contains("douban.com")) return "豆瓣";
            if (host.contains("m1905.com")) return "电影网";
            return "网页";
        } catch (Exception e) {
            return "网页";
        }
    }
}
