package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.model.entity.User;
import com.example.erzhiextractoriginalbackend.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * WeChat Mini Program login and profile management service.
 *
 * <p>Handles jscode2session: exchange login code for openid/unionid/session_key.
 */
@Service
public class WeixinService {

    private static final Logger log = LoggerFactory.getLogger(WeixinService.class);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Value("${app.weixin.appid:wx43b1f5ba1368fc32}")
    private String appid;

    @Value("${app.weixin.secret:a72412266ac1609dde93689f9714d25d}")
    private String secret;

    @Autowired
    private UserRepository userRepository;

    public WeixinService() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Exchange WeChat Mini Program login code for openid and unionid.
     *
     * <p>See https://developers.weixin.qq.com/miniprogram/dev/OpenApiDoc/user-login/code2Session.html
     *
     * @param code the login code from wx.login()
     * @return map containing openid and unionid (session_key is NOT returned for security)
     * @throws Exception if the API call fails or returns an error
     */
    @Transactional
    public Map<String, String> login(String code) throws Exception {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少登录凭证 code");
        }

        log.info("[weixin/login] Processing login request, code: {}...",
                code.substring(0, Math.min(10, code.length())));

        // Call WeChat jscode2session API
        String encodedCode = URLEncoder.encode(code, StandardCharsets.UTF_8);
        String apiUrl = "https://api.weixin.qq.com/sns/jscode2session"
                + "?appid=" + appid
                + "&secret=" + secret
                + "&js_code=" + encodedCode
                + "&grant_type=authorization_code";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        String responseBody = response.body();
        JsonNode json = objectMapper.readTree(responseBody);

        // Check for WeChat API error
        if (json.has("errcode") && json.get("errcode").asInt() != 0) {
            int errcode = json.get("errcode").asInt();
            String errMsg = json.has("errmsg") ? json.get("errmsg").asText() : "";
            log.error("[weixin/login] WeChat API error: {} {}", errcode, errMsg);
            throw new Exception("微信 API 错误: " + errcode + " " + errMsg);
        }

        String openid = json.has("openid") ? json.get("openid").asText() : null;
        String sessionKey = json.has("session_key") ? json.get("session_key").asText() : null;
        String unionid = json.has("unionid") ? json.get("unionid").asText() : null;

        if (openid == null) {
            throw new Exception("微信 API 未返回 openid");
        }

        log.info("[weixin/login] Login success, openid: {}...",
                openid.substring(0, Math.min(12, openid.length())));

        // Upsert User entity
        User user = userRepository.findByOpenid(openid).orElse(null);
        if (user == null) {
            user = User.builder()
                    .openid(openid)
                    .unionid(unionid)
                    .sessionKey(sessionKey)
                    .lastLoginAt(LocalDateTime.now())
                    .build();
        } else {
            user.setUnionid(unionid);
            user.setSessionKey(sessionKey);
            user.setLastLoginAt(LocalDateTime.now());
        }
        userRepository.save(user);

        // Return openid, unionid, role, nickname, and avatarUrl; do NOT return session_key to client
        Map<String, String> result = new HashMap<>();
        result.put("openid", openid);
        if (unionid != null) {
            result.put("unionid", unionid);
        }
        result.put("role", String.valueOf(user.getRole()));
        // 返回已有的昵称和头像（可能为 null）
        if (user.getNickname() != null && !user.getNickname().isEmpty()) {
            result.put("nickname", user.getNickname());
        }
        if (user.getAvatarUrl() != null && !user.getAvatarUrl().isEmpty()) {
            result.put("avatarUrl", user.getAvatarUrl());
        }

        return result;
    }

    /**
     * Update user profile (nickname and avatar).
     * Existing user must be found by openid.
     */
    @Transactional
    public void updateProfile(String openid, String nickname, String avatarUrl) {
        User user = userRepository.findByOpenid(openid)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在"));
        user.setNickname(nickname);
        user.setAvatarUrl(avatarUrl);
        userRepository.save(user);
        log.info("[weixin/update-profile] Updated profile for openid: {}...",
                openid.substring(0, Math.min(12, openid.length())));
    }
}
