package com.trendyol.bot.service;

import com.trendyol.bot.dto.ScrapedProductInfo;
import com.trendyol.bot.model.PriceHistory;
import com.trendyol.bot.model.Product;
import com.trendyol.bot.model.ProductStatus;
import com.trendyol.bot.repository.PriceHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PriceCheckService {
    
    private final ProductService productService;
    private final ScraperService scraperService;
    private final AmazonScraperService amazonScraperService;
    private final TeknosaScraperService teknosaScraperService;
    private final NotificationService notificationService;
    private final PriceHistoryRepository priceHistoryRepository;
    private final FakeDiscountDetectorService fakeDiscountDetectorService;
    private final EmailNotificationService emailNotificationService;
    
    @Transactional
    public void checkAllProducts(org.telegram.telegrambots.meta.bots.AbsSender bot) {
        List<Product> products = productService.getAllActiveProducts();
        log.info("Checking prices for {} products", products.size());
        
        int checkedCount = 0;
        int changedCount = 0;
        int errorCount = 0;
        
        for (Product product : products) {
            try {
                checkedCount++;
                log.info("Checking product: {} at {}", product.getProductName(), product.getUrl());
                
                // URL'den site tipini belirle ve doğru scraper'ı kullan
                ScrapedProductInfo info;
                if (scraperService.isValidTrendyolUrl(product.getUrl())) {
                    info = scraperService.scrapeProductInfo(product.getUrl());
                } else if (amazonScraperService.isValidAmazonUrl(product.getUrl())) {
                    info = amazonScraperService.scrapeProductInfo(product.getUrl());
                } else if (teknosaScraperService.isValidTeknosaUrl(product.getUrl())) {
                    info = teknosaScraperService.scrapeProductInfo(product.getUrl());
                } else {
                    log.warn("Desteklenmeyen URL formatı: {}", product.getUrl());
                    errorCount++;
                    continue;
                }
                
                if (info.hasError()) {
                    log.error("Error checking {}: {}", product.getUrl(), info.getError());
                    errorCount++;
                    continue;
                }
                
                // Handle sold-out products (sadece stok takibi açık olan ürünler için bildirim gönder)
                if (info.isSoldOut()) {
                    if (product.getStatus() != ProductStatus.OUT_OF_STOCK) {
                        // Product just went out of stock
                        Double oldPrice = product.getCurrentPrice();
                        productService.updateProductPrice(product, 0.0, ProductStatus.OUT_OF_STOCK);
                        savePriceHistory(product, 0.0, ProductStatus.OUT_OF_STOCK);
                        
                        // Stok takibi açıksa bildirim gönder
                        Boolean stockTrackingEnabled = product.getStockTrackingEnabled();
                        if (stockTrackingEnabled != null && stockTrackingEnabled) {
                            notificationService.sendSoldOutNotification(bot, product, oldPrice);
                            
                            // Email bildirimi
                            if (product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.EMAIL_ONLY ||
                                product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.BOTH) {
                                emailNotificationService.sendSoldOutEmail(product, oldPrice);
                            }
                            
                            log.info("Sold out notification sent for product: {} (stock tracking enabled)", product.getProductName());
                        } else {
                            log.info("Product {} went out of stock but stock tracking is disabled, no notification sent", product.getProductName());
                        }
                        
                        changedCount++;
                    } else {
                        // Already out of stock - still save to history
                        productService.updateProductPrice(product, 0.0, ProductStatus.OUT_OF_STOCK);
                        savePriceHistory(product, 0.0, ProductStatus.OUT_OF_STOCK);
                    }
                    continue;
                }
                
                // Handle back in stock (sadece stok takibi açık olan ürünler için bildirim gönder)
                if (product.getStatus() == ProductStatus.OUT_OF_STOCK && info.getStatus() == ProductStatus.IN_STOCK) {
                    productService.updateProductPrice(product, info.getPrice(), ProductStatus.IN_STOCK);
                    savePriceHistory(product, info.getPrice(), ProductStatus.IN_STOCK);
                    
                    // Stok takibi açıksa bildirim gönder
                    Boolean stockTrackingEnabled = product.getStockTrackingEnabled();
                    if (stockTrackingEnabled != null && stockTrackingEnabled) {
                        notificationService.sendBackInStockNotification(bot, product, info.getPrice());
                        
                        // Email bildirimi
                        if (product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.EMAIL_ONLY ||
                            product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.BOTH) {
                            emailNotificationService.sendBackInStockEmail(product, info.getPrice());
                        }
                        
                        log.info("Back in stock notification sent for product: {} (stock tracking enabled)", product.getProductName());
                    } else {
                        log.info("Product {} is back in stock but stock tracking is disabled, no notification sent", product.getProductName());
                    }
                    
                    changedCount++;
                    continue;
                }
                
                // Check price change
                if (info.getPrice() != null && product.getCurrentPrice() != null) {
                    // ÖNEMLİ: Eğer ürün stokta değilse, fiyat düşse bile bildirim gönderme
                    if (product.getStatus() == ProductStatus.OUT_OF_STOCK) {
                        log.info("Product {} is out of stock, skipping price change notification even if price dropped", 
                                product.getProductName());
                        // Sadece fiyatı güncelle ama bildirim gönderme
                        productService.updateProductPrice(product, info.getPrice(), ProductStatus.OUT_OF_STOCK);
                        savePriceHistory(product, info.getPrice(), ProductStatus.OUT_OF_STOCK);
                        continue;
                    }
                    
                    double priceDiff = info.getPrice() - product.getCurrentPrice();
                    double absPriceDiff = Math.abs(priceDiff);
                    
                    if (absPriceDiff > 0.01) { // Allow for small decimal differences
                        double percentageChange = Math.abs((absPriceDiff / product.getCurrentPrice()) * 100);
                        double threshold = product.getUser().getPriceChangeThreshold();
                        boolean isPriceDrop = info.getPrice() < product.getCurrentPrice();
                        
                        // Fiyat düştüyse veya eşik değerinin üstündeyse bildirim gönder
                        boolean shouldNotify = isPriceDrop || percentageChange > threshold;
                        
                        if (shouldNotify) {
                            // Price changed significantly or price dropped
                            Double oldPrice = product.getCurrentPrice();
                            productService.updateProductPrice(product, info.getPrice(), ProductStatus.IN_STOCK);
                            savePriceHistory(product, info.getPrice(), ProductStatus.IN_STOCK);
                            
                            // Sahte indirim kontrolü (eğer kullanıcı açmışsa ve fiyat düştüyse)
                            if (product.getUser().getFakeDiscountAlert() && isPriceDrop) {
                                FakeDiscountDetectorService.DiscountAnalysis analysis = 
                                    fakeDiscountDetectorService.analyzeDiscount(product, info.getPrice());
                                
                                // İstatistikleri güncelle
                                productService.updateProductStatistics(
                                    product, 
                                    analysis.getMaxPrice(), 
                                    analysis.getMinPrice(), 
                                    analysis.getAvgPrice()
                                );
                                
                                // Sahte indirim tespit edildiyse ürünü işaretle
                                if (analysis.isFakeDiscount() && analysis.getConfidence() > 50) {
                                    product.setIsFakeDiscount(true);
                                    product.setDiscountAnalysis(analysis.getAnalysis());
                                    productService.updateProductPrice(product, info.getPrice(), ProductStatus.IN_STOCK);
                                    
                                    // Sahte indirim uyarısı gönder
                                    notificationService.sendFakeDiscountAlert(bot, product, oldPrice, info.getPrice(), analysis);
                                }
                            }
                            
                            // Normal bildirim gönder (fiyat düştüyse veya eşik üstündeyse)
                            notificationService.sendPriceChangeNotification(bot, product, oldPrice, info.getPrice());
                            
                            // Email bildirimi (eğer tercih edilmişse)
                            if (product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.EMAIL_ONLY ||
                                product.getUser().getNotificationPreference() == com.trendyol.bot.model.NotificationPreference.BOTH) {
                                emailNotificationService.sendPriceChangeEmail(product, oldPrice, info.getPrice());
                            }
                            
                            if (isPriceDrop) {
                                log.info("Price dropped for {} ({}%), notification sent regardless of threshold", 
                                        product.getProductName(), percentageChange);
                            } else {
                                log.info("Price increased for {} ({}%), notification sent (above threshold {}%)", 
                                        product.getProductName(), percentageChange, threshold);
                            }
                            
                            changedCount++;
                        } else {
                            // Price increased but below threshold - still update
                            productService.updateProductPrice(product, info.getPrice(), ProductStatus.IN_STOCK);
                            savePriceHistory(product, info.getPrice(), ProductStatus.IN_STOCK);
                            log.info("Price increased for {} ({}%) is below threshold ({}%), no notification sent", 
                                    product.getProductName(), percentageChange, threshold);
                        }
                    } else {
                        // No price change - still update last checked time and save to history
                        product.setLastCheckedAt(LocalDateTime.now());
                        productService.updateProductPrice(product, product.getCurrentPrice(), product.getStatus());
                        // Save to history even if price didn't change
                        savePriceHistory(product, product.getCurrentPrice(), product.getStatus());
                        log.debug("Price unchanged for {}, saved to history", product.getProductName());
                    }
                } else if (info.getPrice() != null) {
                    // Price is available but product had no previous price - save to history
                    productService.updateProductPrice(product, info.getPrice(), ProductStatus.IN_STOCK);
                    savePriceHistory(product, info.getPrice(), ProductStatus.IN_STOCK);
                    log.debug("First price recorded for {}, saved to history", product.getProductName());
                }
                
            } catch (Exception e) {
                log.error("Error checking price for product {}: {}", product.getUrl(), e.getMessage(), e);
                errorCount++;
            }
        }
        
        log.info("Price check completed. Checked: {}, Changed: {}, Errors: {}", 
                checkedCount, changedCount, errorCount);
    }
    
    private void savePriceHistory(Product product, Double price, ProductStatus status) {
        PriceHistory history = new PriceHistory();
        history.setProduct(product);
        history.setPrice(price);
        history.setStatus(status);
        priceHistoryRepository.save(history);
    }
}
