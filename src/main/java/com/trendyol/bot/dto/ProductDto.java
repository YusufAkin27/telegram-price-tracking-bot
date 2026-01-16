package com.trendyol.bot.dto;

import com.trendyol.bot.model.ProductStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductDto {
    private Long id;
    private String url;
    private String productName;
    private Double currentPrice;
    private Double initialPrice;
    private ProductStatus status;
    private LocalDateTime lastCheckedAt;
    private LocalDateTime createdAt;
}
