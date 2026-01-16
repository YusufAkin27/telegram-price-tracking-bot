package com.trendyol.bot.dto;

import com.trendyol.bot.model.ProductStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScrapedProductInfo {
    private String productName;
    private Double price;
    private ProductStatus status;
    private String error;
    
    public boolean hasError() {
        return error != null && !error.isEmpty();
    }
    
    public boolean isSoldOut() {
        return status == ProductStatus.OUT_OF_STOCK;
    }
}
