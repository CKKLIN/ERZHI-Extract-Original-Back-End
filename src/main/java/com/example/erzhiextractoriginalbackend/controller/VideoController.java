package com.example.erzhiextractoriginalbackend.controller;

import com.example.erzhiextractoriginalbackend.config.RateLimit;
import com.example.erzhiextractoriginalbackend.model.dto.ApiResponse;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoRequest;
import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.example.erzhiextractoriginalbackend.service.DownloadService;
import com.example.erzhiextractoriginalbackend.service.VideoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/video")
public class VideoController {

    private static final Logger log = LoggerFactory.getLogger(VideoController.class);

    private final VideoService videoService;
    private final DownloadService downloadService;

    public VideoController(VideoService videoService, DownloadService downloadService) {
        this.videoService = videoService;
        this.downloadService = downloadService;
    }

    /**
     * POST /api/video/info
     * Extract video information from a URL or share text.
     */
    @PostMapping("/info")
    @RateLimit(endpoint = "/api/video/info", anonymousLimit = 5, authenticatedLimit = 10)
    public ResponseEntity<ApiResponse<?>> getVideoInfo(@Valid @RequestBody VideoInfoRequest request) {
        try {
            String url = request.getUrl();
            String openid = request.getOpenid();

            if (url == null || url.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(ApiResponse.fail("请提供视频链接"));
            }

            VideoInfoResponse result = videoService.getVideoInfo(url, openid);
            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (IllegalArgumentException e) {
            log.warn("[video/info] Invalid request: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (IllegalStateException e) {
            log.warn("[video/info] Service unavailable: {}", e.getMessage());
            return ResponseEntity.status(503)
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (Exception e) {
            log.error("[video/info] Unexpected error", e);
            return ResponseEntity.status(500)
                    .body(ApiResponse.fail("服务器内部错误，请稍后重试"));
        }
    }

    /**
     * GET /api/video/cache-stats
     * Return dummy cache statistics.
     */
    @GetMapping("/cache-stats")
    public ResponseEntity<Map<String, Object>> getCacheStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("size", 0);
        stats.put("maxSize", 100);
        stats.put("ttl", 300000);
        return ResponseEntity.ok(stats);
    }

    /**
     * GET /api/video/size?url=...
     * Get the file size (Content-Length) of a remote resource.
     */
    @GetMapping("/size")
    public ResponseEntity<?> getFileSize(@RequestParam String url) {
        try {
            if (url == null || url.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "缺少有效的 url 参数"));
            }

            long sizeInBytes = downloadService.getFileSize(url);
            Map<String, Object> result = new HashMap<>();
            result.put("size", sizeInBytes);
            result.put("sizeMB", sizeInBytes / 1048576.0);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("[video/size] Error getting file size for URL: {}", url, e);
            return ResponseEntity.status(502)
                    .body(Map.of("error", "无法获取文件大小"));
        }
    }

    /**
     * GET /api/video/download?url=...&filename=...
     * Proxy download: stream CDN content to the client, bypassing Referer checks.
     */
    @GetMapping("/download")
    public void download(@RequestParam String url,
                         @RequestParam(required = false) String filename,
                         HttpServletRequest request,
                         HttpServletResponse response) {
        try {
            downloadService.proxyDownload(url, filename, request, response);
        } catch (IllegalArgumentException e) {
            log.warn("[video/download] Invalid request: {}", e.getMessage());
            if (!response.isCommitted()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.setContentType("application/json");
                try {
                    response.getWriter().write("{\"error\":\"" + e.getMessage() + "\"}");
                } catch (Exception ignored) {
                    // ok
                }
            }
        } catch (Exception e) {
            log.error("[video/download] Unexpected error", e);
            if (!response.isCommitted()) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.setContentType("application/json");
                try {
                    response.getWriter().write("{\"error\":\"下载服务异常\"}");
                } catch (Exception ignored) {
                    // ok
                }
            }
        }
    }
}
