package com.trendyol.bot.repository;

import com.trendyol.bot.model.Product;
import com.trendyol.bot.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findByUser(User user);
    Optional<Product> findByUserAndUrl(User user, String url);
    boolean existsByUserAndUrl(User user, String url);
    
    @Query("SELECT p FROM Product p WHERE p.user = :user ORDER BY p.createdAt DESC")
    List<Product> findAllByUserOrderByCreatedAtDesc(User user);
    
    @Query("SELECT p FROM Product p WHERE p.status = 'IN_STOCK'")
    List<Product> findAllActiveProducts();
}
