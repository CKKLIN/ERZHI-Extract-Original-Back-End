package com.example.erzhiextractoriginalbackend.config;

import com.example.erzhiextractoriginalbackend.config.RateLimit;
import com.example.erzhiextractoriginalbackend.model.entity.User;
import com.example.erzhiextractoriginalbackend.repository.RateLimitRepository;
import com.example.erzhiextractoriginalbackend.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitRepository rateLimitRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RateLimitInterceptor(RateLimitRepository rateLimitRepository, UserRepository userRepository) {
        this.rateLimitRepository = rateLimitRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        HandlerMethod method = (HandlerMethod) handler;
        RateLimit annotation = method.getMethodAnnotation(RateLimit.class);
        if (annotation == null) {
            return true;
        }

        // Determine identifier
        String openid = request.getParameter("openid");
        if (openid == null || openid.isEmpty()) {
            openid = request.getHeader("X-Openid");
        }

        // Admin users bypass rate limiting entirely
        if (openid != null && !openid.isEmpty()) {
            Optional<User> userOpt = userRepository.findByOpenid(openid);
            if (userOpt.isPresent() && userOpt.get().isAdmin()) {
                return true;
            }
        }

        String identifier;
        int maxCount;
        if (openid != null && !openid.isEmpty()) {
            identifier = "openid:" + openid;
            maxCount = annotation.authenticatedLimit();
        } else {
            identifier = "ip:" + getClientIp(request);
            maxCount = annotation.anonymousLimit();
        }

        // Calculate window start (floor to window boundary)
        int windowSeconds = annotation.windowSeconds();
        long nowSeconds = System.currentTimeMillis() / 1000;
        long windowStartSeconds = (nowSeconds / windowSeconds) * windowSeconds;
        LocalDateTime windowStart = LocalDateTime.ofInstant(
                Instant.ofEpochSecond(windowStartSeconds), ZoneId.systemDefault());

        // Find or create rate limit record
        Optional<com.example.erzhiextractoriginalbackend.model.entity.RateLimit> existing = rateLimitRepository
                .findByIdentifierAndEndpointAndWindowStart(identifier, annotation.endpoint(), windowStart);

        com.example.erzhiextractoriginalbackend.model.entity.RateLimit rateLimit;
        if (existing.isPresent()) {
            rateLimit = existing.get();
            if (rateLimit.getCount() >= maxCount) {
                // Rate limit exceeded
                response.setStatus(429);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(objectMapper.writeValueAsString(Map.of(
                        "success", false,
                        "data", "Too many requests",
                        "timestamp", System.currentTimeMillis()
                )));
                return false;
            }
            rateLimit.setCount(rateLimit.getCount() + 1);
        } else {
            rateLimit = com.example.erzhiextractoriginalbackend.model.entity.RateLimit.builder()
                    .identifier(identifier)
                    .endpoint(annotation.endpoint())
                    .windowStart(windowStart)
                    .count(1)
                    .maxCount(maxCount)
                    .windowSeconds(windowSeconds)
                    .build();
        }
        rateLimitRepository.save(rateLimit);

        // Cleanup old windows
        LocalDateTime expiry = windowStart.minusSeconds(windowSeconds * 2);
        rateLimitRepository.deleteByWindowStartBefore(expiry);

        return true;
    }

    private String getClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty()) {
            return xRealIp;
        }
        return request.getRemoteAddr();
    }
}
