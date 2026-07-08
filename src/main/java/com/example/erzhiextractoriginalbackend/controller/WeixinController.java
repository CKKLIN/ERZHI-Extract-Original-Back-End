package com.example.erzhiextractoriginalbackend.controller;

import com.example.erzhiextractoriginalbackend.model.dto.ApiResponse;
import com.example.erzhiextractoriginalbackend.model.dto.WeixinLoginRequest;
import com.example.erzhiextractoriginalbackend.model.dto.WeixinUpdateProfileRequest;
import com.example.erzhiextractoriginalbackend.service.WeixinService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.Map;

@RestController
@RequestMapping("/api/weixin")
public class WeixinController {

    private static final Logger log = LoggerFactory.getLogger(WeixinController.class);

    private final WeixinService weixinService;

    public WeixinController(WeixinService weixinService) {
        this.weixinService = weixinService;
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
}
