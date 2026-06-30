package com.example.erzhiextractoriginalbackend.service;

import com.example.erzhiextractoriginalbackend.model.entity.User;
import com.example.erzhiextractoriginalbackend.model.entity.WeixinCookie;
import com.example.erzhiextractoriginalbackend.repository.UserRepository;
import com.example.erzhiextractoriginalbackend.repository.WeixinCookieRepository;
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
import java.util.*;

/**
 * WeChat Mini Program login and cookie management service.
 *
 * <p>Handles:
 * <ul>
 *   <li>jscode2session: exchange login code for openid/unionid/session_key</li>
 *   <li>Cookie management: parse, store, and retrieve WeChat Channels cookies</li>
 * </ul>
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

    @Autowired
    private WeixinCookieRepository weixinCookieRepository;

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

    /**
     * Parse and save WeChat Channels cookies.
     *
     * <p>Accepts a raw cookie string in the format "name1=value1; name2=value2".
     * Each cookie is saved as a WeixinCookie entity with a shared batch ID
     * and default domain=".qq.com", path="/".
     *
     * @param cookieString the raw cookie string
     * @return map containing count of cookies saved and their names
     */
    @Transactional
    public Map<String, Object> setCookie(String cookieString) {
        if (cookieString == null || cookieString.trim().isEmpty()) {
            throw new IllegalArgumentException("请输入有效的 Cookie");
        }

        // Parse cookie string into individual cookies
        String[] pairs = cookieString.split(";");
        List<Map<String, String>> parsedCookies = new ArrayList<>();

        for (String pair : pairs) {
            int idx = pair.indexOf('=');
            if (idx == -1) continue;

            String name = pair.substring(0, idx).trim();
            String value = pair.substring(idx + 1).trim();

            if (name.isEmpty() || value.isEmpty()) continue;

            Map<String, String> cookie = new HashMap<>();
            cookie.put("name", name);
            cookie.put("value", value);
            parsedCookies.add(cookie);
        }

        if (parsedCookies.isEmpty()) {
            throw new IllegalArgumentException("Cookie 格式不正确");
        }

        // Generate a batch ID for this set of cookies
        String batchId = UUID.randomUUID().toString().replace("-", "");

        // Save each cookie as WeixinCookie entity
        List<String> names = new ArrayList<>();
        for (Map<String, String> parsed : parsedCookies) {
            WeixinCookie cookie = WeixinCookie.builder()
                    .cookieName(parsed.get("name"))
                    .cookieValue(parsed.get("value"))
                    .domain(".qq.com")
                    .path("/")
                    .batchId(batchId)
                    .build();
            weixinCookieRepository.save(cookie);
            names.add(parsed.get("name"));
        }

        log.info("[weixin/set-cookie] Cookie saved: {} items ({})",
                parsedCookies.size(), String.join(", ", names));

        Map<String, Object> result = new HashMap<>();
        result.put("count", parsedCookies.size());
        result.put("names", names);

        return result;
    }
}
