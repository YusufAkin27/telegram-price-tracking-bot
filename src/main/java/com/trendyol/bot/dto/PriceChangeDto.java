package com.trendyol.bot.dto;

import com.trendyol.bot.model.ProductStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PriceChangeDto {
    private Long productId;
    private String productName;
    private Double oldPrice;
    private Double newPrice;
    private Double priceDifference;
    private Double percentageChange;
    private ProductStatus oldStatus;
    private ProductStatus newStatus;
    private LocalDateTime timestamp;
}
