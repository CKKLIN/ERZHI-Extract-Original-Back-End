package com.example.erzhiextractoriginalbackend.model.entity;

import lombok.*;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "rate_limit", uniqueConstraints = {
    @UniqueConstraint(name = "uk_identifier_endpoint_window", columnNames = {"identifier", "endpoint", "window_start"})
}, indexes = {
    @Index(name = "idx_window_start", columnList = "window_start")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RateLimit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 128)
    private String identifier;

    @Column(nullable = false, length = 50)
    private String endpoint;

    @Column(name = "window_start", nullable = false)
    private LocalDateTime windowStart;

    @Column(nullable = false)
    @Builder.Default
    private Integer count = 0;

    @Column(name = "max_count", nullable = false)
    @Builder.Default
    private Integer maxCount = 10;

    @Column(name = "window_seconds", nullable = false)
    @Builder.Default
    private Integer windowSeconds = 60;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
