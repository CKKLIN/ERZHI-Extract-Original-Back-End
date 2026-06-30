package com.example.erzhiextractoriginalbackend.repository;

import com.example.erzhiextractoriginalbackend.model.entity.RateLimit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.Optional;

public interface RateLimitRepository extends JpaRepository<RateLimit, Long> {
    Optional<RateLimit> findByIdentifierAndEndpointAndWindowStart(String identifier, String endpoint, LocalDateTime windowStart);

    @Modifying
    @Query("DELETE FROM RateLimit r WHERE r.windowStart < ?1")
    void deleteByWindowStartBefore(LocalDateTime expiry);
}
