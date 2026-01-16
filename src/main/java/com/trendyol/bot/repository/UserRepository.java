package com.trendyol.bot.repository;

import com.trendyol.bot.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByTelegramChatId(Long telegramChatId);
    boolean existsByTelegramChatId(Long telegramChatId);
}
