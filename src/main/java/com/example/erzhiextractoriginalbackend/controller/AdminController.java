package com.example.erzhiextractoriginalbackend.controller;

import com.example.erzhiextractoriginalbackend.model.dto.ApiResponse;
import com.example.erzhiextractoriginalbackend.model.entity.PlatformConfig;
import com.example.erzhiextractoriginalbackend.model.entity.User;
import com.example.erzhiextractoriginalbackend.model.enums.Platform;
import com.example.erzhiextractoriginalbackend.repository.PlatformConfigRepository;
import com.example.erzhiextractoriginalbackend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private final PlatformConfigRepository platformConfigRepository;
    private final UserRepository userRepository;

    public AdminController(PlatformConfigRepository platformConfigRepository,
                           UserRepository userRepository) {
        this.platformConfigRepository = platformConfigRepository;
        this.userRepository = userRepository;
    }

    /**
     * GET /api/platforms/enabled
     * 公开接口，返回当前启用的平台 key 列表。
     */
    @GetMapping("/api/platforms/enabled")
    public ResponseEntity<ApiResponse<?>> getEnabledPlatforms() {
        List<PlatformConfig> enabled = platformConfigRepository.findByEnabled(1);
        List<String> keys = enabled.stream()
                .map(PlatformConfig::getPlatformKey)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.ok(keys));
    }

    /**
     * GET /api/admin/platforms
     * 管理员接口，返回全部平台的启用/停用状态。
     * 需要在请求头中传入 X-Openid。
     */
    @GetMapping("/api/admin/platforms")
    public ResponseEntity<ApiResponse<?>> getAllPlatforms(
            @RequestHeader(value = "X-Openid", required = false) String openid) {
        if (!isAdmin(openid)) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.fail("无管理员权限"));
        }

        List<PlatformConfig> configs = platformConfigRepository.findAll();

        // 确保 6 个平台都有记录（首次访问时自动初始化）
        Set<String> existingKeys = configs.stream()
                .map(PlatformConfig::getPlatformKey)
                .collect(Collectors.toSet());

        for (Platform p : Platform.values()) {
            if (!existingKeys.contains(p.getKey())) {
                PlatformConfig pc = PlatformConfig.builder()
                        .platformKey(p.getKey())
                        .enabled(1)
                        .build();
                PlatformConfig saved = platformConfigRepository.save(pc);
                configs.add(saved);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (PlatformConfig pc : configs) {
            Platform platform = Platform.fromKey(pc.getPlatformKey());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("platformKey", pc.getPlatformKey());
            item.put("name", platform != null ? platform.getName() : pc.getPlatformKey());
            item.put("enabled", pc.getEnabled() == 1);
            result.add(item);
        }

        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    /**
     * PUT /api/admin/platforms
     * 管理员接口，批量更新平台启用/停用状态。
     * 需要在请求头中传入 X-Openid。
     */
    @Transactional
    @PutMapping("/api/admin/platforms")
    public ResponseEntity<ApiResponse<?>> updatePlatforms(
            @RequestHeader(value = "X-Openid", required = false) String openid,
            @RequestBody Map<String, Object> body) {
        if (!isAdmin(openid)) {
            return ResponseEntity.status(403)
                    .body(ApiResponse.fail("无管理员权限"));
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> platforms = (List<Map<String, Object>>) body.get("platforms");
        if (platforms == null || platforms.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.fail("platforms 不能为空"));
        }

        int updated = 0;
        for (Map<String, Object> item : platforms) {
            String key = (String) item.get("platformKey");
            Boolean enabled = (Boolean) item.get("enabled");
            if (key == null || enabled == null) continue;

            // 验证 platformKey 是否合法
            if (Platform.fromKey(key) == null) {
                log.warn("[admin/platforms] Invalid platform key ignored: {}", key);
                continue;
            }

            Optional<PlatformConfig> opt = platformConfigRepository.findByPlatformKey(key);
            PlatformConfig pc;
            if (opt.isPresent()) {
                pc = opt.get();
            } else {
                // 不存在则创建
                pc = PlatformConfig.builder()
                        .platformKey(key)
                        .enabled(1)
                        .build();
            }
            pc.setEnabled(enabled ? 1 : 0);
            platformConfigRepository.save(pc);
            updated++;
        }

        log.info("[admin/platforms] {} platforms updated by admin", updated);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("updated", updated)));
    }

    /**
     * 校验管理员权限。
     */
    private boolean isAdmin(String openid) {
        if (openid == null || openid.isEmpty()) {
            return false;
        }
        Optional<User> userOpt = userRepository.findByOpenid(openid);
        return userOpt.isPresent() && userOpt.get().isAdmin();
    }
}
