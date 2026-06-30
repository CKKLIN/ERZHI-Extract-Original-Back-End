package com.example.erzhiextractoriginalbackend.service;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;

@Component
public class PlaywrightService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightService.class);

    private Playwright playwright;
    private Browser browser;

    @PostConstruct
    public void init() {
        log.info("Starting Playwright browser...");
        playwright = Playwright.create();

        List<String> args = new ArrayList<>();
        args.add("--no-sandbox");
        args.add("--disable-setuid-sandbox");
        args.add("--disable-dev-shm-usage");
        args.add("--disable-gpu");
        args.add("--disable-blink-features=AutomationControlled");
        args.add("--disable-web-security");
        args.add("--disable-features=IsolateOrigins,site-per-process");
        args.add("--disable-background-timer-throttling");
        args.add("--disable-renderer-backgrounding");
        args.add("--max_old_space_size=512");

        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setHeadless(true)
                .setArgs(args));

        log.info("Browser started");
    }

    public Browser getBrowser() {
        return browser;
    }

    @Override
    public void destroy() {
        log.info("Shutting down Playwright browser...");
        if (browser != null) {
            try {
                browser.close();
                log.info("Browser closed");
            } catch (Exception e) {
                log.error("Failed to close browser: {}", e.getMessage());
            }
        }
        if (playwright != null) {
            try {
                playwright.close();
            } catch (Exception e) {
                log.error("Failed to close Playwright: {}", e.getMessage());
            }
        }
    }
}
