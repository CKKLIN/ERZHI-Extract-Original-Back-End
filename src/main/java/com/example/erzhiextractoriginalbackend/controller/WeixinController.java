package com.example.erzhiextractoriginalbackend.controller;

import com.example.erzhiextractoriginalbackend.model.dto.ApiResponse;
import com.example.erzhiextractoriginalbackend.model.dto.WeixinLoginRequest;
import com.example.erzhiextractoriginalbackend.model.dto.WeixinSetCookieRequest;
import com.example.erzhiextractoriginalbackend.model.dto.WeixinUpdateProfileRequest;
import com.example.erzhiextractoriginalbackend.service.WeixinBridgeClient;
import com.example.erzhiextractoriginalbackend.service.WeixinService;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/weixin")
public class WeixinController {

    private static final Logger log = LoggerFactory.getLogger(WeixinController.class);

    private final WeixinService weixinService;
    private final WeixinBridgeClient weixinBridgeClient;

    public WeixinController(WeixinService weixinService,
                            WeixinBridgeClient weixinBridgeClient) {
        this.weixinService = weixinService;
        this.weixinBridgeClient = weixinBridgeClient;
    }

    /**
     * POST /api/weixin/login
     * Exchange WeChat Mini Program login code for openid and unionid.
     */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<?>> login(@Valid @RequestBody WeixinLoginRequest request) {
        try {
            String code = request.getCode();

            log.info("[weixin/login] Processing login request, code: {}...",
                    code.substring(0, Math.min(10, code.length())));

            Map<String, String> result = weixinService.login(code);

            log.info("[weixin/login] Login success, openid: {}...",
                    result.get("openid").substring(0, Math.min(12, result.get("openid").length())));

            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (IllegalArgumentException e) {
            log.warn("[weixin/login] Invalid request: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (Exception e) {
            log.error("[weixin/login] Login failed: {}", e.getMessage());
            return ResponseEntity.status(500)
                    .body(ApiResponse.fail("登录失败，请稍后重试"));
        }
    }

    /**
     * POST /api/weixin/update-profile
     * Update user nickname and avatar.
     */
    @PostMapping("/update-profile")
    public ResponseEntity<ApiResponse<?>> updateProfile(@Valid @RequestBody WeixinUpdateProfileRequest request) {
        try {
            weixinService.updateProfile(request.getOpenid(), request.getNickname(), request.getAvatarUrl());
            return ResponseEntity.ok(ApiResponse.ok("ok"));
        } catch (IllegalArgumentException e) {
            log.warn("[weixin/update-profile] Invalid request: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (Exception e) {
            log.error("[weixin/update-profile] Error: {}", e.getMessage());
            return ResponseEntity.status(500)
                    .body(ApiResponse.fail("更新资料失败"));
        }
    }

    /**
     * POST /api/weixin/set-cookie
     * Parse and save WeChat Channels cookies.
     */
    @PostMapping("/set-cookie")
    public ResponseEntity<ApiResponse<?>> setCookie(@Valid @RequestBody WeixinSetCookieRequest request) {
        try {
            String cookieString = request.getCookie();

            Map<String, Object> result = weixinService.setCookie(cookieString);

            log.info("[weixin/set-cookie] Cookie saved: {} items ({})",
                    result.get("count"), String.join(", ", (java.util.List<String>) result.get("names")));

            return ResponseEntity.ok(ApiResponse.ok(result));
        } catch (IllegalArgumentException e) {
            log.warn("[weixin/set-cookie] Invalid request: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail(e.getMessage()));
        } catch (Exception e) {
            log.error("[weixin/set-cookie] Error: {}", e.getMessage());
            return ResponseEntity.status(500)
                    .body(ApiResponse.fail("设置 Cookie 失败"));
        }
    }

    /**
     * GET /api/weixin/bridge-status
     * 查询视频号桥接代理的运行状态。
     *
     * <p>前端管理员页面可通过此接口判断桥接是否可用。
     */
    @GetMapping("/bridge-status")
    public ResponseEntity<ApiResponse<?>> bridgeStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("configured", weixinBridgeClient.isConfigured());

        if (weixinBridgeClient.isConfigured()) {
            boolean healthy = weixinBridgeClient.isHealthy();
            status.put("healthy", healthy);

            if (healthy) {
                JsonNode proxyStatus = weixinBridgeClient.getProxyStatus();
                if (proxyStatus != null) {
                    status.put("proxy", proxyStatus);
                }
            }
        }

        return ResponseEntity.ok(ApiResponse.ok(status));
    }
}
