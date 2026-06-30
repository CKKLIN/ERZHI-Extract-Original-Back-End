package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks;
import com.example.erzhiextractoriginalbackend.model.dto.DownloadLinks.DownloadLink;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.util.KuaishouUrlParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class KuaishouScraper implements ScraperStrategy {

    private static final Logger log = LoggerFactory.getLogger(KuaishouScraper.class);

    private static final String STEALTH_SCRIPT =
            "Object.defineProperty(navigator, 'webdriver', { get: () => undefined });\n" +
            "window.chrome = { runtime: {} };\n" +
            "Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });\n" +
            "Object.defineProperty(navigator, 'languages', { get: () => ['zh-CN', 'zh', 'en'] });";

    private static final String DISMISS_SCRIPT = """
            (function() {
              var selectors = [
                '[class*="login"]', '[class*="dialog"]', '[class*="modal"]',
                '[class*="popup"]', '[class*="guide"]', '[id*="login"]',
                '[id*="dialog"]', '[class*="download-modal"]', '[class*="close-btn"]',
                '[class*="mask"]', '[class*="overlay"]',
              ];
              selectors.forEach(function(sel) {
                document.querySelectorAll(sel).forEach(function(el) {
                  try { el.remove(); } catch(e){}
                });
              });

              document.querySelectorAll('[class*="close"], [class*="Close"]').forEach(function(el) {
                try { el.click(); } catch(e){}
              });

              document.body.style.overflow = 'auto';
              document.documentElement.style.overflow = 'auto';
            })();
            """;

    private static final String EXTRACT_SCRIPT = """
            (function() {
              var result = { videos: [], title: '', url: window.location.href, description: '' };

              // 1. Try from SSR state (__NUXT__)
              try {
                var nuxt = window.__NUXT__;
                if (nuxt && nuxt.state) {
                  var state = nuxt.state;
                  function findVideo(obj, depth) {
                    if (!obj || depth > 5) return null;
                    if (obj.videoUrl || obj.videoSrc || obj.playUrl || obj.src) {
                      return obj;
                    }
                    if (Array.isArray(obj)) {
                      for (var i = 0; i < obj.length; i++) {
                        var found = findVideo(obj[i], depth + 1);
                        if (found) return found;
                      }
                    } else if (typeof obj === 'object') {
                      for (var key in obj) {
                        if (key === 'video' || key === 'data' || key === 'currentWork' || key === 'workInfo') {
                          var found = findVideo(obj[key], depth + 1);
                          if (found) return found;
                        }
                      }
                    }
                    return null;
                  }
                  var videoInfo = findVideo(state, 0);
                  if (videoInfo) {
                    if (videoInfo.videoUrl) result.description = JSON.stringify(videoInfo);
                  }
                }
              } catch(e) {}

              // 2. Try from __INITIAL_STATE__
              try {
                var initState = window.__INITIAL_STATE__;
                if (initState && initState.video) {
                  result.description = initState.video.caption || result.description;
                  result.title = initState.video.caption || '';
                }
              } catch(e) {}

              // 3. DOM video element extraction
              var videos = document.querySelectorAll('video');
              videos.forEach(function(v, i) {
                var srcList = [];
                v.querySelectorAll('source').forEach(function(s) {
                  if (s.src) srcList.push(s.src);
                  var ds = s.getAttribute('data-src') || s.getAttribute('data-original');
                  if (ds) srcList.push(ds);
                });
                var ds = v.getAttribute('data-src') || v.getAttribute('data-original') || v.getAttribute('data-url');
                if (ds) srcList.push(ds);

                result.videos.push({
                  index: i, src: v.src || '', currentSrc: v.currentSrc || '',
                  sources: srcList, poster: v.poster || '',
                  duration: v.duration || 0, currentTime: v.currentTime || 0,
                  paused: v.paused, muted: v.muted, readyState: v.readyState,
                  width: v.videoWidth || 0, height: v.videoHeight || 0,
                });
              });

              // 4. Extract page title (remove " - \\u5FEB\\u624B" suffix)
              var fullTitle = document.title || '';
              result.title = result.title || fullTitle.replace(/\\\\s*[-–—|]\\\\s*\\u5FEB\\u624B.*$/, '').trim();

              // 5. Extract description from meta
              if (!result.description) {
                var metaDesc = document.querySelector('meta[name="description"]');
                if (metaDesc) result.description = (metaDesc.content || '').trim();
              }

              return result;
            })();
            """;

    private static final Pattern PATTERN_BR = Pattern.compile("[?&]br=(\\d+)");

    private static final Pattern HTML_MP4_PATTERN =
            Pattern.compile("https?://[^\"'\\s<>]+\\.mp4[^\"'\\s<>]*", Pattern.CASE_INSENSITIVE);

    @Override
    public boolean supports(String url) {
        return KuaishouUrlParser.isValidKuaishouUrl(url);
    }

    @Override
    public VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException {
        int timeout = 40000;
        if (options != null && options.get("timeout") instanceof Number) {
            timeout = ((Number) options.get("timeout")).intValue();
        }

        List<String> capturedUrls = Collections.synchronizedList(new ArrayList<>());

        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setViewportSize(1280, 720)
                .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .setLocale("zh-CN"));

        try {
            context.addInitScript(STEALTH_SCRIPT);

            Page page = context.newPage();

            // Intercept requests for video URLs
            page.onRequest(request -> {
                String reqUrl = request.url();
                if (reqUrl != null && (
                        reqUrl.contains(".mp4") || reqUrl.contains("m3u8") ||
                        (reqUrl.contains("video") && reqUrl.contains("play")) ||
                        reqUrl.contains("ksv") || reqUrl.contains("txmov2") ||
                        reqUrl.contains("video") && reqUrl.contains("transcode")
                )) {
                    if (reqUrl.startsWith("http")) {
                        capturedUrls.add(reqUrl);
                    }
                }
            });

            // Intercept responses for video URLs
            page.onResponse(response -> {
                String respUrl = response.url();
                String contentType = response.headers().getOrDefault("content-type", "");
                if ((contentType.contains("video/") || contentType.contains("audio/")) ||
                        respUrl != null && (respUrl.contains(".mp4") || respUrl.contains("m3u8"))) {
                    if (respUrl != null && respUrl.startsWith("http")) {
                        capturedUrls.add(respUrl);
                    }
                }
            });

            // 1. Navigate
            log.info("[KuaishouScraper] Navigating to: {}", url);
            try {
                page.navigate(url, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                        .setTimeout(timeout));
                log.info("[KuaishouScraper] Page loaded, final URL: {}", page.url());
            } catch (Exception navErr) {
                log.warn("[KuaishouScraper] Navigation timeout/error: {}, continuing...", navErr.getMessage());
            }

            // 2. Wait for initial render
            safeWait(page, 5000, "initial render");

            // 3. Dismiss popups
            safeEval(page, DISMISS_SCRIPT, "dismiss popups");
            try { page.keyboard().press("Escape"); } catch (Exception ignored) {}
            safeWait(page, 2000, "after popup dismiss");

            // 4. Click to trigger playback
            try { page.mouse().click(640, 400); } catch (Exception ignored) {}
            safeWait(page, 4000, "wait for playback");

            // 5. Dismiss popups again
            safeEval(page, DISMISS_SCRIPT, "second dismiss popups");
            safeWait(page, 2000, "final wait");

            // 6. Extract video info from DOM
            Map<String, Object> videoData = safeEval(page, EXTRACT_SCRIPT, "extract video info");
            if (videoData == null) {
                return null;
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> videos = (List<Map<String, Object>>) videoData.getOrDefault("videos", Collections.emptyList());
            log.info("[KuaishouScraper] Found {} video elements in DOM", videos.size());

            // 7. HTML fallback if no captured URLs
            List<String> htmlMp4Urls = new ArrayList<>();
            if (capturedUrls.isEmpty()) {
                try {
                    String html = page.content();
                    Matcher matcher = HTML_MP4_PATTERN.matcher(html);
                    Set<String> unique = new LinkedHashSet<>();
                    while (matcher.find() && unique.size() < 10) {
                        unique.add(matcher.group());
                    }
                    htmlMp4Urls.addAll(unique);
                } catch (Exception ignored) {}
            }

            // 8. Collect DOM sources
            List<String> domSources = new ArrayList<>();
            for (Map<String, Object> v : videos) {
                String src = (String) v.getOrDefault("src", "");
                if (src.startsWith("http")) domSources.add(src);
                String currentSrc = (String) v.getOrDefault("currentSrc", "");
                if (currentSrc.startsWith("http")) domSources.add(currentSrc);
                @SuppressWarnings("unchecked")
                List<String> sources = (List<String>) v.getOrDefault("sources", Collections.emptyList());
                for (String s : sources) {
                    if (s != null && s.startsWith("http")) domSources.add(s);
                }
            }

            // Deduplicate all raw URLs
            Set<String> allRawUrls = new LinkedHashSet<>();
            allRawUrls.addAll(capturedUrls);
            allRawUrls.addAll(domSources);
            allRawUrls.addAll(htmlMp4Urls);

            // 9. Classify and pick best per bucket
            List<LinkEntry> combined = new ArrayList<>();
            List<LinkEntry> video = new ArrayList<>();
            List<LinkEntry> audio = new ArrayList<>();
            Set<String> seenUrls = new HashSet<>();

            for (String rawUrl : allRawUrls) {
                String type = classifyUrl(rawUrl);
                if (type == null || seenUrls.contains(rawUrl)) continue;
                seenUrls.add(rawUrl);

                int br = extractBitrate(rawUrl);
                LinkEntry entry = new LinkEntry(rawUrl, type, br, formatBitrate(br));

                switch (type) {
                    case "combined" -> combined.add(entry);
                    case "video" -> video.add(entry);
                    case "audio" -> audio.add(entry);
                }
            }

            DownloadLinks downloadLinks = new DownloadLinks();
            downloadLinks.setCombined(pickBest(combined));
            downloadLinks.setVideo(pickBest(video));
            downloadLinks.setAudio(pickBest(audio));

            log.info("[KuaishouScraper] Best links: combined={}, video={}, audio={}",
                    downloadLinks.getCombined() != null ? "1" : "0",
                    downloadLinks.getVideo() != null ? "1" : "0",
                    downloadLinks.getAudio() != null ? "1" : "0");

            // 10. Build response
            Map<String, Object> mainVideo = videos.isEmpty() ? new HashMap<>() : videos.get(0);
            String currentUrl = (String) videoData.getOrDefault("url", url);
            boolean isPhoto = currentUrl.contains("/photo/");

            return VideoInfoResponse.builder()
                    .title((String) videoData.getOrDefault("title", "Unknown Title"))
                    .url(currentUrl)
                    .description((String) videoData.getOrDefault("description", ""))
                    .poster((String) mainVideo.getOrDefault("poster", ""))
                    .duration(toInteger(mainVideo.get("duration")))
                    .width(toInteger(mainVideo.get("width")))
                    .height(toInteger(mainVideo.get("height")))
                    .downloadLinks(downloadLinks)
                    .platform("kuaishou")
                    .postType(isPhoto ? "image-text" : "video")
                    .build();

        } catch (Exception err) {
            log.error("[KuaishouScraper] Exception: {}", err.getMessage());
            return null;
        } finally {
            try { context.close(); } catch (Exception ignored) {}
        }
    }

    // ---- Helper methods ----

    /**
     * Classify a URL into 'combined', 'video', 'audio', or null (filtered out).
     */
    private static String classifyUrl(String url) {
        if (url == null || !url.startsWith("http")) return null;

        String lower = url.toLowerCase();

        // Filter static resources
        if (lower.contains("static.yximgs.com")) return null;
        if (lower.contains("js/") && lower.contains(".js")) return null;
        if (lower.contains("css/") && lower.contains(".css")) return null;
        if (lower.contains("image/") && (lower.contains(".png") || lower.contains(".jpg") ||
                lower.contains(".webp"))) return null;

        // Kuaishou CDN video
        if ((lower.contains("ksv") || lower.contains("kuaishou") && lower.contains("video") ||
                lower.contains("txmov2")) && (lower.contains(".mp4") || lower.contains("m3u8"))) {
            return "combined";
        }

        // Audio
        if (lower.contains("media-audio") || lower.contains("audio") && lower.contains("track") ||
                lower.contains("/audio/")) {
            return "audio";
        }

        // Video-only
        if (lower.contains("media-video") || lower.contains("video") && lower.contains("track")) {
            return "video";
        }

        // mp4/m3u8 video streams
        if (lower.contains(".mp4") || lower.contains("m3u8") || lower.contains("video")) {
            return "combined";
        }

        return null;
    }

    /**
     * Extract bitrate from URL query parameter br=.
     */
    private static int extractBitrate(String url) {
        try {
            Matcher m = PATTERN_BR.matcher(url);
            if (m.find()) {
                return Integer.parseInt(m.group(1));
            }
        } catch (Exception ignored) {}
        return 0;
    }

    /**
     * Format bitrate value to human-readable string.
     */
    private static String formatBitrate(int br) {
        if (br == 0) return null;
        if (br >= 1000) return String.format("%.1f Mbps", br / 1000.0);
        return br + " Kbps";
    }

    /**
     * Pick the best link from a list (sorted by bitrate descending).
     */
    private static DownloadLink pickBest(List<LinkEntry> links) {
        if (links.isEmpty()) return null;
        links.sort((a, b) -> Integer.compare(b.br, a.br));
        LinkEntry best = links.get(0);
        return DownloadLink.builder()
                .url(best.url)
                .type(best.type)
                .quality(best.quality)
                .build();
    }

    // ---- Utility methods ----

    private static void safeWait(Page page, int ms, String label) {
        try {
            page.waitForTimeout(ms);
        } catch (Exception e) {
            log.warn("[KuaishouScraper] {} wait error: {}", label, e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T safeEval(Page page, String script, String label) {
        try {
            return (T) page.evaluate(script);
        } catch (Exception e) {
            log.warn("[KuaishouScraper] {} eval error: {}", label, e.getMessage());
            return null;
        }
    }

    private static Integer toInteger(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return 0;
    }

    /**
     * Internal data holder for link entries during sorting/filtering.
     */
    private static class LinkEntry {
        final String url;
        final String type;
        final int br;
        final String quality;

        LinkEntry(String url, String type, int br, String quality) {
            this.url = url;
            this.type = type;
            this.br = br;
            this.quality = quality;
        }
    }
}
