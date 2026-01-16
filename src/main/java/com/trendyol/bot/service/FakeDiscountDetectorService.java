package com.trendyol.bot.service;

import com.trendyol.bot.model.PriceHistory;
import com.trendyol.bot.model.Product;
import com.trendyol.bot.repository.PriceHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class FakeDiscountDetectorService {
    
    private final PriceHistoryRepository priceHistoryRepository;
    
    /**
     * Sahte indirim tespiti yapar
     * @param product Ürün
     * @param currentPrice Mevcut fiyat
     * @return Sahte indirim analizi sonucu
     */
    public DiscountAnalysis analyzeDiscount(Product product, Double currentPrice) {
        List<PriceHistory> history = priceHistoryRepository.findByProductOrderByRecordedAtDesc(product);
        
        if (history.isEmpty() || history.size() < 3) {
            // Yeterli geçmiş veri yok
            return DiscountAnalysis.builder()
                    .isFakeDiscount(false)
                    .confidence(0.0)
                    .analysis("Yeterli fiyat geçmişi yok. Analiz için en az 3 fiyat kaydı gereklidir.")
                    .build();
        }
        
        // Son 30 günün fiyatlarını al
        List<Double> recentPrices = history.stream()
                .limit(30)
                .map(PriceHistory::getPrice)
                .filter(price -> price > 0) // Stokta olmayan ürünleri filtrele
                .collect(Collectors.toList());
        
        if (recentPrices.size() < 3) {
            return DiscountAnalysis.builder()
                    .isFakeDiscount(false)
                    .confidence(0.0)
                    .analysis("Yeterli geçerli fiyat kaydı yok.")
                    .build();
        }
        
        // İstatistikleri hesapla
        double maxPrice = recentPrices.stream().mapToDouble(Double::doubleValue).max().orElse(currentPrice);
        double minPrice = recentPrices.stream().mapToDouble(Double::doubleValue).min().orElse(currentPrice);
        double avgPrice = recentPrices.stream().mapToDouble(Double::doubleValue).average().orElse(currentPrice);
        
        // Sahte indirim tespiti algoritması
        boolean isFakeDiscount = false;
        double confidence = 0.0;
        StringBuilder analysis = new StringBuilder();
        
        // 1. Fiyat çok yüksek bir seviyeden düşmüşse (sahte indirim ihtimali)
        if (currentPrice < avgPrice) {
            double discountPercentage = ((avgPrice - currentPrice) / avgPrice) * 100;
            
            // Eğer fiyat ortalama fiyatın %20'den fazla altındaysa şüpheli
            if (discountPercentage > 20) {
                // Ancak bu fiyat daha önce de görülmüş mü kontrol et
                boolean priceSeenBefore = recentPrices.stream()
                        .anyMatch(price -> Math.abs(price - currentPrice) < (currentPrice * 0.05)); // %5 tolerans
                
                if (!priceSeenBefore && currentPrice < minPrice) {
                    // Bu fiyat hiç görülmemiş ve minimum fiyattan bile düşük - şüpheli
                    isFakeDiscount = true;
                    confidence = Math.min(90.0, discountPercentage);
                    analysis.append(String.format("⚠️ ŞÜPHELİ İNDİRİM!\n\n"));
                    analysis.append(String.format("• Mevcut fiyat: %.2f TL\n", currentPrice));
                    analysis.append(String.format("• Ortalama fiyat: %.2f TL\n", avgPrice));
                    analysis.append(String.format("• En düşük fiyat: %.2f TL\n", minPrice));
                    analysis.append(String.format("• İndirim oranı: %%%.1f\n\n", discountPercentage));
                    analysis.append("Bu fiyat daha önce görülmemiş. Sahte indirim olabilir!");
                } else if (priceSeenBefore) {
                    // Bu fiyat daha önce görülmüş - gerçek indirim olabilir
                    isFakeDiscount = false;
                    confidence = 20.0;
                    analysis.append(String.format("✅ GERÇEK İNDİRİM\n\n"));
                    analysis.append(String.format("• Mevcut fiyat: %.2f TL\n", currentPrice));
                    analysis.append(String.format("• Ortalama fiyat: %.2f TL\n", avgPrice));
                    analysis.append(String.format("• İndirim oranı: %%%.1f\n\n", discountPercentage));
                    analysis.append("Bu fiyat daha önce de görülmüş. Gerçek indirim olabilir.");
                }
            } else {
                // Normal fiyat değişimi
                isFakeDiscount = false;
                confidence = 10.0;
                analysis.append(String.format("📊 Normal fiyat değişimi\n\n"));
                analysis.append(String.format("• Mevcut fiyat: %.2f TL\n", currentPrice));
                analysis.append(String.format("• Ortalama fiyat: %.2f TL\n", avgPrice));
            }
        } else if (currentPrice > avgPrice) {
            // Fiyat artmış
            isFakeDiscount = false;
            confidence = 5.0;
            analysis.append(String.format("📈 Fiyat artışı\n\n"));
            analysis.append(String.format("• Mevcut fiyat: %.2f TL\n", currentPrice));
            analysis.append(String.format("• Ortalama fiyat: %.2f TL\n", avgPrice));
        } else {
            // Fiyat değişmemiş
            isFakeDiscount = false;
            confidence = 0.0;
            analysis.append("Fiyat değişikliği yok.");
        }
        
        return DiscountAnalysis.builder()
                .isFakeDiscount(isFakeDiscount)
                .confidence(confidence)
                .analysis(analysis.toString())
                .maxPrice(maxPrice)
                .minPrice(minPrice)
                .avgPrice(avgPrice)
                .currentPrice(currentPrice)
                .build();
    }
    
    @lombok.Builder
    @lombok.Data
    public static class DiscountAnalysis {
        private boolean isFakeDiscount;
        private double confidence; // 0-100 arası güven seviyesi
        private String analysis;
        private double maxPrice;
        private double minPrice;
        private double avgPrice;
        private double currentPrice;
    }
}
