package com.trendyol.bot.service;

import com.trendyol.bot.dto.ScrapedProductInfo;
import com.trendyol.bot.model.ProductStatus;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class ScraperService {
    
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36";
    private static final Pattern URL_PATTERN = Pattern.compile("https?://(www\\.)?(trendyol\\.com|ty\\.gl|tyml\\.gl|trendyol-milla\\.com).*");
    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d+[,\\.]?\\d*)\\s*(TL|₺)");
    
    @Value("${trendyol.scraper.timeout:15000}")
    private int timeout;
    
    @Value("${trendyol.scraper.retry-count:3}")
    private int retryCount;
    
    @Value("${trendyol.scraper.delay-min:1000}")
    private int delayMin;
    
    @Value("${trendyol.scraper.delay-max:3000}")
    private int delayMax;
    
    private final Random random = new Random();
    
    public boolean isValidTrendyolUrl(String url) {
        return url != null && URL_PATTERN.matcher(url).matches();
    }
    
    public String normalizeUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            return url;
        }
        
        url = url.trim();
        
        // URL'i normalize et
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        
        // www. ekle yoksa (Trendyol için)
        if (url.contains("trendyol.com") && !url.contains("www.")) {
            url = url.replace("trendyol.com", "www.trendyol.com");
        }
        
        return url;
    }
    
    public String getFullUrl(String url) {
        // URL'i normalize et - redirect takibi yerine direkt normalize et
        try {
            // URL'i normalize et
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                url = "https://" + url;
            }
            
            // www. ekle yoksa (Trendyol için)
            if (url.contains("trendyol.com") && !url.contains("www.")) {
                url = url.replace("trendyol.com", "www.trendyol.com");
            }
            
            // Redirect takibi yapmaya çalış (opsiyonel - başarısız olursa orijinal URL kullanılır)
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setRequestMethod("HEAD");
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setConnectTimeout(5000); // Kısa timeout
                connection.setReadTimeout(5000);
                
                int responseCode = connection.getResponseCode();
                if (responseCode >= 200 && responseCode < 400) {
                    String finalUrl = connection.getURL().toString();
                    connection.disconnect();
                    return finalUrl;
                }
                connection.disconnect();
            } catch (Exception redirectEx) {
                // Redirect takibi başarısız - orijinal URL'i kullan
                log.debug("Redirect takibi atlandı, normalize edilmiş URL kullanılıyor: {}", url);
            }
        } catch (Exception e) {
            log.debug("URL normalize edilemedi, orijinal URL kullanılıyor: {}", url);
        }
        return url;
    }
    
    public ScrapedProductInfo scrapeProductInfo(String url) {
        String lastError = null;
        
        for (int attempt = 0; attempt < retryCount; attempt++) {
            try {
                log.info("Scraping attempt {}/{} for {}", attempt + 1, retryCount, url);
                
                String fullUrl = getFullUrl(url);
                
                if (!isValidTrendyolUrl(fullUrl)) {
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, "URL does not belong to Trendyol");
                }
                
                if (attempt > 0) {
                    long delay = (long) (Math.pow(2, attempt) * 1000 + random.nextInt(2000) + 1000);
                    log.info("Waiting {}ms before retry...", delay);
                    Thread.sleep(delay);
                } else {
                    addRandomDelay();
                }
                
                // URL'i normalize et
                if (!fullUrl.startsWith("http://") && !fullUrl.startsWith("https://")) {
                    fullUrl = "https://" + fullUrl;
                }
                
                // www. ekle yoksa
                if (fullUrl.contains("trendyol.com") && !fullUrl.contains("www.")) {
                    fullUrl = fullUrl.replace("trendyol.com", "www.trendyol.com");
                }
                
                Document doc = Jsoup.connect(fullUrl)
                        .userAgent(USER_AGENT)
                        .timeout(timeout)
                        .followRedirects(true)
                        .maxBodySize(0) // Sınırsız body size
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                        .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
                        .header("Accept-Encoding", "gzip, deflate, br")
                        .header("Connection", "keep-alive")
                        .header("Upgrade-Insecure-Requests", "1")
                        .header("Sec-Fetch-Dest", "document")
                        .header("Sec-Fetch-Mode", "navigate")
                        .header("Sec-Fetch-Site", "none")
                        .header("Cache-Control", "max-age=0")
                        .ignoreHttpErrors(true)
                        .ignoreContentType(true)
                        .get();
                
                // Extract product name
                String productName = extractProductName(doc);
                
                // Check stock status
                ProductStatus status = checkStockStatus(doc);
                
                if (status == ProductStatus.OUT_OF_STOCK) {
                    log.info("Product is sold out: {}", productName);
                    return new ScrapedProductInfo(productName, 0.0, ProductStatus.OUT_OF_STOCK, "Tükendi");
                }
                
                // Extract price
                Double price = extractPrice(doc);
                
                if (productName == null || productName.isEmpty()) {
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, "Could not extract product name");
                }
                
                if (price == null || price <= 0) {
                    log.warn("Could not extract price for product: {}", productName);
                    return new ScrapedProductInfo(productName, null, ProductStatus.IN_STOCK, "Could not extract price");
                }
                
                log.info("Successfully scraped - Product: {}, Price: {} TL", productName, price);
                return new ScrapedProductInfo(productName, price, ProductStatus.IN_STOCK, null);
                
            } catch (IOException e) {
                lastError = "Connection error: " + e.getMessage();
                log.warn("Connection error for {}, attempt {}: {}", url, attempt + 1, e.getMessage());
                
                // Eğer "www.trendyol.com" hatası varsa, URL'i düzelt ve tekrar dene
                if (e.getMessage() != null && e.getMessage().contains("www.trendyol.com")) {
                    log.info("URL düzeltilip tekrar deneniyor...");
                    if (!url.contains("www.")) {
                        url = url.replace("trendyol.com", "www.trendyol.com");
                        log.info("Düzeltilmiş URL: {}", url);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                lastError = "Interrupted: " + e.getMessage();
                break;
            } catch (Exception e) {
                lastError = "Unexpected error: " + e.getMessage();
                log.warn("Unexpected error for {}, attempt {}: {}", url, attempt + 1, e.getMessage());
            }
        }
        
        log.error("All {} attempts failed for {}. Last error: {}", retryCount, url, lastError);
        return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, 
                String.format("Failed after %d attempts. Last error: %s", retryCount, lastError));
    }
    
    private String extractProductName(Document doc) {
        // Method 1: New Trendyol structure - h1 with data-testid
        Element h1 = doc.selectFirst("h1[data-testid=product-name]");
        if (h1 != null) {
            return h1.text().trim();
        }
        
        // Method 2: General h1 search
        h1 = doc.selectFirst("h1");
        if (h1 != null) {
            return h1.text().trim();
        }
        
        // Method 3: Extract from title
        Element title = doc.selectFirst("title");
        if (title != null) {
            String titleText = title.text();
            if (titleText != null && titleText.contains("-")) {
                return titleText.split("-")[0].trim();
            }
        }
        
        return null;
    }
    
    private ProductStatus checkStockStatus(Document doc) {
        // Method 1: Add to cart button check (data-testid ile)
        Element addToCartBtn = doc.selectFirst("button[data-testid=add-to-cart-button], button[data-testid=addToBasket]");
        if (addToCartBtn != null) {
            String btnText = addToCartBtn.text().toLowerCase();
            if (btnText.contains("sepete ekle") || btnText.contains("sepete at")) {
                return ProductStatus.IN_STOCK;
            } else if (btnText.contains("tükendi") || btnText.contains("stok yok") || 
                      btnText.contains("mevcut değil") || btnText.contains("satışta değil")) {
                return ProductStatus.OUT_OF_STOCK;
            }
        }
        
        // Method 2: Disabled button check
        Elements disabledButtons = doc.select("button[disabled], button[aria-disabled=true]");
        for (Element btn : disabledButtons) {
            String classes = btn.className().toLowerCase();
            String btnText = btn.text().toLowerCase();
            if ((classes.contains("add-to-cart") || classes.contains("sepete-ekle") ||
                 btnText.contains("sepete ekle")) && 
                (btnText.contains("tükendi") || btnText.contains("stok yok") ||
                 classes.contains("disabled") || classes.contains("out-of-stock"))) {
                return ProductStatus.OUT_OF_STOCK;
            }
        }
        
        // Method 3: Out of stock class/attribute check
        Element outOfStockElement = doc.selectFirst("[class*=out-of-stock], [class*=outOfStock], [class*=tukendi], [data-stock-status=out]");
        if (outOfStockElement != null) {
            return ProductStatus.OUT_OF_STOCK;
        }
        
        // Method 4: Out of stock messages
        Elements stockElements = doc.select("div, span, p, h1, h2, h3, button");
        for (Element element : stockElements) {
            String text = element.text().toLowerCase();
            String classes = element.className().toLowerCase();
            if (text.length() < 100 && 
                (text.contains("tükendi") || text.contains("stok yok") || 
                 text.contains("mevcut değil") || text.contains("satışta değil") ||
                 classes.contains("out-of-stock") || classes.contains("outofstock") ||
                 classes.contains("tukendi"))) {
                if (!text.contains("window") && !text.contains("function") && !text.contains("var ")) {
                    return ProductStatus.OUT_OF_STOCK;
                }
            }
        }
        
        return ProductStatus.IN_STOCK;
    }
    
    private Double extractPrice(Document doc) {
        // Method 1: New Trendyol structure - data-testid price
        Element priceContainer = doc.selectFirst("div[data-testid=price]");
        if (priceContainer != null) {
            Double price = extractPriceFromContainer(priceContainer);
            if (price != null) {
                log.info("Found price via data-testid: {}", price);
                return price;
            }
        }
        
        // Method 2: price-price class
        Elements pricePriceDivs = doc.select("div.price-price");
        for (Element div : pricePriceDivs) {
            Double price = extractPriceFromContainer(div);
            if (price != null) {
                log.info("Found price via price-price class: {}", price);
                return price;
            }
        }
        
        // Method 3: campaign-price
        Element campaignPrice = doc.selectFirst("p.campaign-price");
        if (campaignPrice != null) {
            Double price = parsePrice(campaignPrice.text());
            if (price != null) {
                log.info("Found price via campaign-price: {}", price);
                return price;
            }
        }
        
        // Method 4: prc-dsc
        Element prcDsc = doc.selectFirst("span.prc-dsc");
        if (prcDsc != null) {
            Double price = parsePrice(prcDsc.text());
            if (price != null) {
                log.info("Found price via prc-dsc: {}", price);
                return price;
            }
        }
        
        // Method 5: General TL/₺ search
        Elements priceElements = doc.select("*:contains(TL), *:contains(₺)");
        for (Element element : priceElements) {
            String text = element.text();
            Double price = parsePrice(text);
            if (price != null && price >= 0.01 && price <= 100000) {
                log.info("Found price via general search: {}", price);
                return price;
            }
        }
        
        return null;
    }
    
    private Double extractPriceFromContainer(Element container) {
        // Try discounted price first
        Element discounted = container.selectFirst("span.price-view-discounted");
        if (discounted != null) {
            Double price = parsePrice(discounted.text());
            if (price != null) return price;
        }
        
        // Try original price
        Element original = container.selectFirst("span.price-view-original");
        if (original != null) {
            Double price = parsePrice(original.text());
            if (price != null) return price;
        }
        
        // Try any price-view span
        Elements priceViews = container.select("span[class*=price-view]");
        for (Element span : priceViews) {
            String text = span.text();
            if (text.contains("TL") || text.contains("₺")) {
                Double price = parsePrice(text);
                if (price != null) return price;
            }
        }
        
        // Try any span with TL/₺
        Elements spans = container.select("span");
        for (Element span : spans) {
            String text = span.text();
            if (text.contains("TL") || text.contains("₺")) {
                Double price = parsePrice(text);
                if (price != null) return price;
            }
        }
        
        return null;
    }
    
    private Double parsePrice(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        
        // Remove spaces and replace comma with dot
        String cleaned = text.replace(".", "").replace(",", ".").trim();
        
        Matcher matcher = PRICE_PATTERN.matcher(cleaned);
        if (matcher.find()) {
            try {
                String priceStr = matcher.group(1).replace(",", ".");
                double price = Double.parseDouble(priceStr);
                if (price >= 0.01 && price <= 100000) {
                    return price;
                }
            } catch (NumberFormatException e) {
                // Ignore
            }
        }
        
        return null;
    }
    
    private void addRandomDelay() {
        try {
            int delay = delayMin + random.nextInt(delayMax - delayMin);
            Thread.sleep(delay);
            log.debug("Added {}ms delay", delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
