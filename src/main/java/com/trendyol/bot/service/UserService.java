package com.trendyol.bot.service;

import com.trendyol.bot.model.NotificationPreference;
import com.trendyol.bot.model.User;
import com.trendyol.bot.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {
    
    private final UserRepository userRepository;
    
    @Transactional
    public User getOrCreateUser(Long telegramChatId, String username, String firstName) {
        Optional<User> existing = userRepository.findByTelegramChatId(telegramChatId);
        
        if (existing.isPresent()) {
            User user = existing.get();
            // Update username and firstName if provided
            if (username != null && !username.isEmpty()) {
                user.setUsername(username);
            }
            if (firstName != null && !firstName.isEmpty()) {
                user.setFirstName(firstName);
            }
            return userRepository.save(user);
        }
        
        // Create new user
        User newUser = new User();
        newUser.setTelegramChatId(telegramChatId);
        newUser.setUsername(username);
        newUser.setFirstName(firstName);
        newUser.setPriceChangeThreshold(5.0);
        
        return userRepository.save(newUser);
    }
    
    public Optional<User> findByTelegramChatId(Long telegramChatId) {
        return userRepository.findByTelegramChatId(telegramChatId);
    }
    
    @Transactional
    public User updateThreshold(User user, Double threshold) {
        if (threshold < 0 || threshold > 100) {
            throw new IllegalArgumentException("Eşik değeri 0-100 arasında olmalıdır.");
        }
        user.setPriceChangeThreshold(threshold);
        return userRepository.save(user);
    }
    
    @Transactional
    public User updateNotificationPreference(User user, NotificationPreference preference) {
        user.setNotificationPreference(preference);
        return userRepository.save(user);
    }
    
    @Transactional
    public User updateEmail(User user, String email) {
        user.setEmail(email);
        return userRepository.save(user);
    }
    
    @Transactional
    public User updateFakeDiscountAlert(User user, Boolean enabled) {
        user.setFakeDiscountAlert(enabled);
        return userRepository.save(user);
    }
    
    @Transactional
    public User updatePriceHistoryEnabled(User user, Boolean enabled) {
        user.setPriceHistoryEnabled(enabled);
        return userRepository.save(user);
    }
}
