package com.example.erzhiextractoriginalbackend.repository;

import com.example.erzhiextractoriginalbackend.model.entity.VideoRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;

public interface VideoRecordRepository extends JpaRepository<VideoRecord, Long> {
    Optional<VideoRecord> findByVideoIdAndPlatform(String videoId, String platform);
    Page<VideoRecord> findByOpenidOrderByCreatedAtDesc(String openid, Pageable pageable);
    Page<VideoRecord> findByPlatformOrderByCreatedAtDesc(String platform, Pageable pageable);
}
