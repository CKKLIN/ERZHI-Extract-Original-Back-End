package com.example.erzhiextractoriginalbackend.model.entity;

import lombok.*;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "video_record", indexes = {
    @Index(name = "idx_user_id", columnList = "user_id"),
    @Index(name = "idx_openid", columnList = "openid"),
    @Index(name = "idx_platform", columnList = "platform"),
    @Index(name = "idx_video_id", columnList = "video_id"),
    @Index(name = "idx_created_at", columnList = "created_at")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VideoRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(length = 64)
    private String openid;

    @Column(nullable = false, length = 20)
    private String platform;

    @Column(name = "source_url", nullable = false, length = 1000)
    private String sourceUrl;

    @Column(name = "normalized_url", length = 500)
    private String normalizedUrl;

    @Column(name = "video_id", length = 128)
    private String videoId;

    @Column(length = 500)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(length = 1000)
    private String poster;

    private Integer duration;

    private Integer width;

    private Integer height;

    @Column(name = "post_type", length = 20)
    private String postType;

    @Column(name = "author_name", length = 200)
    private String authorName;

    @Column(name = "author_avatar", length = 1000)
    private String authorAvatar;

    @Column(name = "download_links", columnDefinition = "JSON")
    private String downloadLinks;

    @Column(name = "raw_data", columnDefinition = "JSON")
    private String rawData;

    @Column(nullable = false)
    @Builder.Default
    private Boolean success = true;

    @Column(name = "error_msg", length = 500)
    private String errorMsg;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "elapsed_ms")
    private Integer elapsedMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
