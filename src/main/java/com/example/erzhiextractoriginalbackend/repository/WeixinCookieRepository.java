package com.example.erzhiextractoriginalbackend.repository;

import com.example.erzhiextractoriginalbackend.model.entity.WeixinCookie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface WeixinCookieRepository extends JpaRepository<WeixinCookie, Long> {
    List<WeixinCookie> findByBatchId(String batchId);
    List<WeixinCookie> findAllByOrderByCreatedAtDesc();

    @Modifying
    @Query("DELETE FROM WeixinCookie w WHERE w.batchId = ?1")
    void deleteByBatchId(String batchId);
}
