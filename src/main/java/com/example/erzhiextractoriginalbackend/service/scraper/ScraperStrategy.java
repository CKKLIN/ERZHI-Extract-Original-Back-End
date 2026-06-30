package com.example.erzhiextractoriginalbackend.service.scraper;

import com.example.erzhiextractoriginalbackend.model.dto.VideoInfoResponse;
import com.microsoft.playwright.Browser;

import java.io.IOException;
import java.util.Map;

public interface ScraperStrategy {

    boolean supports(String url);

    VideoInfoResponse scrape(Browser browser, String url, Map<String, Object> options) throws IOException;

    default boolean needsBrowser() {
        return true;
    }
}
