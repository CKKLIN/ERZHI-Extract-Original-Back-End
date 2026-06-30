package com.example.erzhiextractoriginalbackend.repository;

import com.example.erzhiextractoriginalbackend.model.entity.SearchHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SearchHistoryRepository extends JpaRepository<SearchHistory, Long> {
    Page<SearchHistory> findByOpenidOrderByCreatedAtDesc(String openid, Pageable pageable);
}
