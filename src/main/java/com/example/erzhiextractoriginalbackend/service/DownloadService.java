package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.util.PlatformUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Service for proxying video/audio downloads from CDNs and checking file sizes.
 *
 * <p>Bypasses CDN Referer checks by forwarding requests with appropriate
 * Referer/Origin headers and streaming the response back to the client.
 */
@Service
public class DownloadService {

    private static final Logger log = LoggerFactory.getLogger(DownloadService.class);

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private final HttpClient httpClient;

    @Value("${app.timeout.size-check:15000}")
    private int timeoutSizeCheck;

    @Value("${app.timeout.download:120000}")
    private int timeoutDownload;

    public DownloadService() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Get the file size (Content-Length) of a remote resource.
     * Used by the mini-program to determine if a file exceeds download limits.
     *
     * @param url the CDN URL to check
     * @return the file size in bytes
     * @throws Exception if the request fails or content-length cannot be determined
     */
    public long getFileSize(String url) throws Exception {
        if (url == null || !url.startsWith("http")) {
            throw new IllegalArgumentException("缺少有效的 url 参数");
        }

        String referer = PlatformUtils.getRefererByCdnUrl(url);
        String origin = referer.replaceAll("/+$", "");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .header("Referer", referer)
                .header("Origin", origin)
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofMillis(timeoutSizeCheck))
                .build();

        try {
            HttpResponse<Void> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.discarding());
            int statusCode = response.statusCode();

            if (statusCode >= 400) {
                throw new Exception("CDN returned status " + statusCode);
            }

            long contentLength = response.headers()
                    .firstValueAsLong("Content-Length")
                    .orElse(0L);

            if (contentLength <= 0) {
                throw new Exception("Content-Length not available");
            }

            return contentLength;

        } catch (java.net.http.HttpConnectTimeoutException e) {
            throw new Exception("获取文件大小超时", e);
        } catch (Exception e) {
            log.error("[size] HEAD request failed: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * Proxy download: stream CDN response to client with appropriate headers.
     * Bypasses CDN Referer/Origin checks and forwards Range headers for
     * partial content (video seeking).
     *
     * @param url      the CDN URL to download from
     * @param filename suggested filename (optional, can be null)
     * @param request  the client HTTP request (for Range header forwarding)
     * @param response the client HTTP response (for streaming)
     */
    public void proxyDownload(String url, String filename,
                              HttpServletRequest request, HttpServletResponse response) {
        if (url == null || !url.startsWith("http")) {
            throw new IllegalArgumentException("缺少有效的 url 参数");
        }

        log.info("[download] Proxy download: {}", url.substring(0, Math.min(100, url.length())));

        String referer = PlatformUtils.getRefererByCdnUrl(url);
        String origin = referer.replaceAll("/+$", "");

        // Determine if the URL is an image based on extension
        boolean isImage = url.matches(".*\\.(jpg|jpeg|png|webp|gif|bmp|svg|heic|heif)(\\?|$).*");

        try {
            // Build request to CDN
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Referer", referer)
                    .header("Origin", origin)
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofMillis(timeoutDownload));

            // Forward Range header from client request (for video seeking)
            String clientRange = request.getHeader("Range");
            if (clientRange != null) {
                requestBuilder.header("Range", clientRange);
            }

            HttpRequest cdnRequest = requestBuilder.GET().build();

            // Send request and get response
            HttpResponse<InputStream> cdnResponse = httpClient.send(cdnRequest,
                    HttpResponse.BodyHandlers.ofInputStream());

            int statusCode = cdnResponse.statusCode();

            if (statusCode >= 400) {
                response.setStatus(statusCode);
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"error\":\"CDN returned " + statusCode + "\"}");
                return;
            }

            // Extract response headers
            String contentType = cdnResponse.headers()
                    .firstValue("Content-Type").orElse("video/mp4");
            var contentLength = cdnResponse.headers().firstValue("Content-Length");
            var contentRange = cdnResponse.headers().firstValue("Content-Range");
            boolean isImageContentType = contentType.startsWith("image/");

            // Determine extension from content type
            String ext = determineExtension(contentType);

            String name = (filename != null ? filename : "video") + "." + ext;

            // Set response headers
            response.setStatus(statusCode);
            response.setHeader("Content-Type", contentType);
            contentLength.ifPresent(len -> response.setHeader("Content-Length", len));
            contentRange.ifPresent(cr -> response.setHeader("Content-Range", cr));
            response.setHeader("Accept-Ranges", "bytes");

            // Image: longer cache; video/audio: no cache
            if (isImage || isImageContentType) {
                response.setHeader("Cache-Control", "public, max-age=3600");
            } else {
                response.setHeader("Cache-Control", "no-cache");
            }

            // Content-Disposition: inline for images, attachment for others (non-Range)
            if (statusCode != 206) {
                if (isImage || isImageContentType) {
                    response.setHeader("Content-Disposition", "inline");
                } else {
                    String encodedName = java.net.URLEncoder.encode(name, "UTF-8")
                            .replace("+", "%20");
                    response.setHeader("Content-Disposition",
                            "attachment; filename=\"" + encodedName + "\"");
                }
            }

            // Stream CDN response body to client
            try (InputStream in = cdnResponse.body();
                 OutputStream out = response.getOutputStream()) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                }
                out.flush();
            }

        } catch (java.net.http.HttpConnectTimeoutException e) {
            log.error("[download] CDN request timeout: {}", e.getMessage());
            if (!response.isCommitted()) {
                try {
                    response.setStatus(HttpServletResponse.SC_GATEWAY_TIMEOUT);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"CDN请求超时\"}");
                } catch (Exception ignored) {
                    // ok
                }
            }
        } catch (Exception e) {
            log.error("[download] Error: {}", e.getMessage());
            if (!response.isCommitted()) {
                try {
                    response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"无法连接到CDN服务器\"}");
                } catch (Exception ignored) {
                    // ok
                }
            }
        }
    }

    /**
     * Determine file extension from content-type value.
     */
    private String determineExtension(String contentType) {
        if (contentType == null) return "mp4";

        String ct = contentType.toLowerCase();

        if (ct.contains("mp4") || ct.contains("video")) return "mp4";
        if (ct.contains("audio") || ct.contains("mpeg")) return "mp3";
        if (ct.contains("jpeg") || ct.contains("jpg")) return "jpg";
        if (ct.contains("png")) return "png";
        if (ct.contains("webp")) return "webp";
        if (ct.contains("heic") || ct.contains("heif")) return "heic";
        if (ct.contains("gif")) return "gif";
        if (ct.contains("svg")) return "svg";
        if (ct.contains("bmp")) return "bmp";

        return "mp4";
    }
}
