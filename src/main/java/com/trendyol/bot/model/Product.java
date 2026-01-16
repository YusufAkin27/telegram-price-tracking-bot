package com.trendyol.bot.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "products", 
       uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "url"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Product {
    
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(nullable = false, length = 1000)
    private String url;
    
    @Column(nullable = false)
    private String productName;
    
    @Column(nullable = false)
    private Double currentPrice;
    
    @Column(nullable = false)
    private Double initialPrice;
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductStatus status = ProductStatus.IN_STOCK;
    
    private LocalDateTime lastCheckedAt;
    
    // Fiyat istatistikleri (sahte indirim tespiti için)
    @Column(nullable = true)
    private Double highestPrice; // En yüksek fiyat
    
    @Column(nullable = true)
    private Double lowestPrice; // En düşük fiyat
    
    @Column(nullable = true)
    private Double averagePrice; // Ortalama fiyat
    
    @Column(nullable = true)
    private Integer priceCheckCount; // Kaç kez fiyat kontrol edildi
    
    @Column(nullable = true)
    private Boolean isFakeDiscount = false; // Sahte indirim mi?
    
    @Column(length = 500)
    private String discountAnalysis; // İndirim analizi açıklaması
    
    @Column(nullable = false)
    private Boolean stockTrackingEnabled = false; // Stok takibi aktif mi?
    
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PriceHistory> priceHistory = new ArrayList<>();
    
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
    
    @Column(nullable = false)
    private LocalDateTime updatedAt;
    
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (lastCheckedAt == null) {
            lastCheckedAt = LocalDateTime.now();
        }
    }
    
    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
