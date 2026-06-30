package com.example.erzhiextractoriginalbackend.controller;

import com.example.erzhiextractoriginalbackend.config.RateLimit;
import com.example.erzhiextractoriginalbackend.model.dto.ApiResponse;
import com.example.erzhiextractoriginalbackend.model.dto.MovieSearchRequest;
import com.example.erzhiextractoriginalbackend.model.dto.MovieSearchResponse;
import com.example.erzhiextractoriginalbackend.service.MovieSearchService;
import com.example.erzhiextractoriginalbackend.service.PlaywrightService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/movie")
public class MovieController {

    private static final Logger log = LoggerFactory.getLogger(MovieController.class);

    private final MovieSearchService movieSearchService;
    private final PlaywrightService playwrightService;

    public MovieController(MovieSearchService movieSearchService, PlaywrightService playwrightService) {
        this.movieSearchService = movieSearchService;
        this.playwrightService = playwrightService;
    }

    /**
     * POST /api/movie/search
     * Search for movies/videos across multiple platforms (Bilibili, Bing, YouTube).
     */
    @PostMapping("/search")
    @RateLimit(endpoint = "/api/movie/search", anonymousLimit = 20, authenticatedLimit = 20)
    public ResponseEntity<ApiResponse<?>> search(@Valid @RequestBody MovieSearchRequest request) {
        long startTime = System.currentTimeMillis();

        try {
            String query = request.getQuery().trim();

            log.info("[movie/search] Searching: \"{}\"", query);

            MovieSearchResponse result = movieSearchService.search(query,
                    playwrightService.getBrowser());

            long elapsed = System.currentTimeMillis() - startTime;
            log.info("[movie/search] Complete: \"{}\" -> {} results ({}ms)",
                    query, result.getTotal(), elapsed);

            ApiResponse<MovieSearchResponse> response = ApiResponse.ok(result);
            response.setElapsed(elapsed);

            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            log.warn("[movie/search] Invalid request: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (Exception e) {
            log.error("[movie/search] Unexpected error", e);
            return ResponseEntity.status(500)
                    .body(ApiResponse.fail("搜索服务异常，请稍后重试"));
        }
    }
}
