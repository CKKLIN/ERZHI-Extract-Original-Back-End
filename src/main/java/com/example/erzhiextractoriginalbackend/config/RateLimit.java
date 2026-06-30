package com.example.erzhiextractoriginalbackend.config;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {
    /** Rate limit key prefix — endpoint path like /api/video/info */
    String endpoint();
    /** Max requests per window for anonymous users */
    int anonymousLimit() default 5;
    /** Max requests per window for authenticated users (with openid) */
    int authenticatedLimit() default 10;
    /** Window duration in seconds */
    int windowSeconds() default 60;
}
