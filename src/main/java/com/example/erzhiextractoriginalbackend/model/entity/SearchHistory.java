package com.example.erzhiextractoriginalbackend.model.entity;

import lombok.*;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "search_history", indexes = {
    @Index(name = "idx_user_id", columnList = "user_id"),
    @Index(name = "idx_openid", columnList = "openid"),
    @Index(name = "idx_query", columnList = "query"),
    @Index(name = "idx_created_at", columnList = "created_at")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SearchHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(length = 64)
    private String openid;

    @Column(nullable = false, length = 200)
    private String query;

    @Column(name = "total_results")
    @Builder.Default
    private Integer totalResults = 0;

    @Column(name = "bilibili_count")
    @Builder.Default
    private Integer bilibiliCount = 0;

    @Column(name = "bing_count")
    @Builder.Default
    private Integer bingCount = 0;

    @Column(name = "youtube_count")
    @Builder.Default
    private Integer youtubeCount = 0;

    @Column(name = "elapsed_ms")
    private Integer elapsedMs;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
