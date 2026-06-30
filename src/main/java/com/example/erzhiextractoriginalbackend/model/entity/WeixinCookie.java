package com.example.erzhiextractoriginalbackend.model.entity;

import lombok.*;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "weixin_cookie", indexes = {
    @Index(name = "idx_cookie_name", columnList = "cookie_name"),
    @Index(name = "idx_batch_id", columnList = "batch_id")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WeixinCookie {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cookie_name", nullable = false, length = 100)
    private String cookieName;

    @Column(name = "cookie_value", nullable = false, length = 1000)
    private String cookieValue;

    @Column(length = 200)
    @Builder.Default
    private String domain = ".qq.com";

    @Column(length = 200)
    @Builder.Default
    private String path = "/";

    @Column
    private Long expires;

    @Column(name = "http_only")
    @Builder.Default
    private Boolean httpOnly = false;

    @Column
    @Builder.Default
    private Boolean secure = false;

    @Column(name = "same_site", length = 20)
    private String sameSite;

    @Column(name = "batch_id", length = 64)
    private String batchId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
