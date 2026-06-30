package com.example.erzhiextractoriginalbackend.model.entity;

import lombok.*;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "platform_config")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlatformConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "platform_key", nullable = false, unique = true, length = 32)
    private String platformKey;

    /**
     * 0=停用, 1=启用
     */
    @Builder.Default
    @Column(nullable = false)
    private Integer enabled = 1;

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
