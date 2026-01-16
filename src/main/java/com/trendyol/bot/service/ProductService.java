package com.trendyol.bot.service;

import com.trendyol.bot.dto.ScrapedProductInfo;
import com.trendyol.bot.model.PriceHistory;
import com.trendyol.bot.model.Product;
import com.trendyol.bot.model.ProductStatus;
import com.trendyol.bot.model.User;
import com.trendyol.bot.repository.PriceHistoryRepository;
import com.trendyol.bot.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductService {
    
    private final ProductRepository productRepository;
    private final ScraperService scraperService;
    private final AmazonScraperService amazonScraperService;
    private final TeknosaScraperService teknosaScraperService;
    private final PriceHistoryRepository priceHistoryRepository;
    
    @Transactional
    public Product addProduct(User user, String url) {
        // Check if product already exists for this user
        Optional<Product> existing = productRepository.findByUserAndUrl(user, url);
        if (existing.isPresent()) {
            throw new IllegalArgumentException("Bu ürün zaten takip ediliyor.");
        }
        
        // URL'den site tipini belirle ve doğru scraper'ı kullan
        ScrapedProductInfo info;
        if (scraperService.isValidTrendyolUrl(url)) {
            log.info("Trendyol URL tespit edildi, Trendyol scraper kullanılıyor");
            info = scraperService.scrapeProductInfo(url);
        } else if (amazonScraperService.isValidAmazonUrl(url)) {
            log.info("Amazon URL tespit edildi, Amazon scraper kullanılıyor");
            info = amazonScraperService.scrapeProductInfo(url);
        } else if (teknosaScraperService.isValidTeknosaUrl(url)) {
            log.info("Teknosa URL tespit edildi, Teknosa scraper kullanılıyor");
            info = teknosaScraperService.scrapeProductInfo(url);
        } else {
            throw new IllegalArgumentException("Desteklenmeyen URL formatı. Sadece Trendyol, Amazon ve Teknosa linkleri desteklenmektedir.");
        }
        
        if (info.hasError()) {
            throw new RuntimeException("Ürün bilgileri alınamadı: " + info.getError());
        }
        
        // Create product
        Product product = new Product();
        product.setUser(user);
        product.setUrl(url);
        product.setProductName(info.getProductName());
        
        if (info.isSoldOut()) {
            product.setCurrentPrice(0.0);
            product.setInitialPrice(0.0);
            product.setStatus(ProductStatus.OUT_OF_STOCK);
        } else {
            product.setCurrentPrice(info.getPrice());
            product.setInitialPrice(info.getPrice());
            product.setStatus(ProductStatus.IN_STOCK);
        }
        
        product.setLastCheckedAt(LocalDateTime.now());
        
        return productRepository.save(product);
    }
    
    @Transactional
    public boolean removeProduct(User user, String url) {
        Optional<Product> product = productRepository.findByUserAndUrl(user, url);
        if (product.isPresent()) {
            productRepository.delete(product.get());
            return true;
        }
        return false;
    }
    
    public List<Product> getAllProducts(User user) {
        return productRepository.findAllByUserOrderByCreatedAtDesc(user);
    }
    
    @Transactional
    public Product updateProductPrice(Product product, Double newPrice, ProductStatus newStatus) {
        product.setCurrentPrice(newPrice);
        product.setStatus(newStatus);
        product.setLastCheckedAt(LocalDateTime.now());
        return productRepository.save(product);
    }
    
    public List<Product> getAllActiveProducts() {
        return productRepository.findAllActiveProducts();
    }
    
    public Optional<Product> findByUserAndUrl(User user, String url) {
        return productRepository.findByUserAndUrl(user, url);
    }
    
    public Product getProductByUrl(User user, String url) {
        return productRepository.findByUserAndUrl(user, url).orElse(null);
    }
    
    public List<PriceHistory> getPriceHistory(Product product) {
        return priceHistoryRepository.findByProductOrderByRecordedAtDesc(product);
    }
    
    @Transactional
    public Product updateProductStatistics(Product product, Double maxPrice, Double minPrice, Double avgPrice) {
        product.setHighestPrice(maxPrice);
        product.setLowestPrice(minPrice);
        product.setAveragePrice(avgPrice);
        if (product.getPriceCheckCount() == null) {
            product.setPriceCheckCount(0);
        }
        product.setPriceCheckCount(product.getPriceCheckCount() + 1);
        return productRepository.save(product);
    }
}
