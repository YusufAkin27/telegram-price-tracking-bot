package com.trendyol.bot.repository;

import com.trendyol.bot.model.PriceHistory;
import com.trendyol.bot.model.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface PriceHistoryRepository extends JpaRepository<PriceHistory, Long> {
    List<PriceHistory> findByProductOrderByRecordedAtDesc(Product product);
    
    @Query("SELECT ph FROM PriceHistory ph WHERE ph.product = :product ORDER BY ph.recordedAt DESC")
    List<PriceHistory> findLatestByProduct(Product product);
    
    void deleteByProduct(Product product);
    
    @Query("SELECT ph FROM PriceHistory ph WHERE ph.recordedAt < :beforeDate")
    List<PriceHistory> findOlderThan(LocalDateTime beforeDate);
}
