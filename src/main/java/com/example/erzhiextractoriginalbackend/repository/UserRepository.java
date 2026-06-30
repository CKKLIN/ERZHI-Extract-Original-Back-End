package com.example.erzhiextractoriginalbackend.repository;

import com.example.erzhiextractoriginalbackend.model.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByOpenid(String openid);
}
