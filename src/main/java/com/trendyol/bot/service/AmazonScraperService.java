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
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class AmazonScraperService {
    
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final Pattern URL_PATTERN = Pattern.compile("https?://(www\\.)?(amazon\\.com\\.tr|amzn\\.to)[^\\s]+");
    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d+[,\\.]?\\d*)\\s*(TL|₺)");
    
    @Value("${trendyol.scraper.timeout:30000}")
    private int timeout;
    
    @Value("${trendyol.scraper.retry-count:3}")
    private int retryCount;
    
    @Value("${trendyol.scraper.delay-min:2000}")
    private int delayMin;
    
    @Value("${trendyol.scraper.delay-max:5000}")
    private int delayMax;
    
    private final Random random = new Random();
    
    public boolean isValidAmazonUrl(String url) {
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
        
        // www. ekle yoksa
        if (url.contains("amazon.com.tr") && !url.contains("www.")) {
            url = url.replace("amazon.com.tr", "www.amazon.com.tr");
        }
        
        return url;
    }
    
    public ScrapedProductInfo scrapeProductInfo(String url) {
        String lastError = null;
        url = normalizeUrl(url);
        
        for (int attempt = 0; attempt < retryCount; attempt++) {
            try {
                log.info("Amazon scraping attempt {}/{} for {}", attempt + 1, retryCount, url);
                
                if (!isValidAmazonUrl(url)) {
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, "URL does not belong to Amazon.com.tr");
                }
                
                if (attempt > 0) {
                    long delay = (long) (Math.pow(2, attempt) * 1000 + random.nextInt(2000) + 1000);
                    log.info("Waiting {}ms before retry...", delay);
                    Thread.sleep(delay);
                } else {
                    addRandomDelay();
                }
                
                Document doc = Jsoup.connect(url)
                        .userAgent(USER_AGENT)
                        .timeout(timeout)
                        .followRedirects(true)
                        .maxBodySize(0)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7")
                        .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
                        .header("Accept-Encoding", "gzip, deflate, br")
                        .header("Connection", "keep-alive")
                        .header("Upgrade-Insecure-Requests", "1")
                        .header("Sec-Fetch-Dest", "document")
                        .header("Sec-Fetch-Mode", "navigate")
                        .header("Sec-Fetch-Site", "none")
                        .header("Sec-Fetch-User", "?1")
                        .header("Cache-Control", "max-age=0")
                        .header("Referer", "https://www.amazon.com.tr/")
                        .header("DNT", "1")
                        .header("sec-ch-ua", "\"Not_A Brand\";v=\"8\", \"Chromium\";v=\"120\", \"Google Chrome\";v=\"120\"")
                        .header("sec-ch-ua-mobile", "?0")
                        .header("sec-ch-ua-platform", "\"Windows\"")
                        .cookie("session-id", "") // Amazon sometimes checks for cookies
                        .cookie("session-id-time", "")
                        .ignoreHttpErrors(true)
                        .ignoreContentType(true)
                        .get();
                
                // Check if Amazon blocked the request (CAPTCHA or bot detection)
                String pageTitle = doc.title();
                String pageText = doc.text().toLowerCase();
                
                // Check for Amazon bot detection pages
                if (pageTitle != null && (pageTitle.contains("Sorry") || pageTitle.contains("Robot") || 
                    pageTitle.contains("CAPTCHA") || pageText.contains("sorry, we just need to make sure") ||
                    pageText.contains("enter the characters you see") || pageText.contains("unusual traffic"))) {
                    log.warn("Amazon bot detection triggered. Page title: {}", pageTitle);
                    lastError = "Amazon bot detection triggered. Please try again later.";
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                }
                
                // Check HTTP status code
                int statusCode = doc.connection().response().statusCode();
                if (statusCode >= 400 && statusCode < 500) {
                    log.warn("Amazon returned HTTP {} for URL: {}", statusCode, url);
                    if (statusCode == 403) {
                        lastError = "Amazon blocked the request (403 Forbidden). Bot detection may be active.";
                    } else if (statusCode == 429) {
                        lastError = "Too many requests to Amazon. Please wait before trying again.";
                    } else {
                        lastError = "HTTP " + statusCode + " error from Amazon";
                    }
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                }
                
                // Check if page is empty or invalid
                if (doc.body() == null || doc.body().text().trim().isEmpty()) {
                    log.warn("Amazon returned empty page for URL: {}", url);
                    lastError = "Amazon returned empty page. Bot detection may be active.";
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                }
                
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
                
                log.info("Successfully scraped Amazon - Product: {}, Price: {} TL", productName, price);
                return new ScrapedProductInfo(productName, price, ProductStatus.IN_STOCK, null);
                
            } catch (IOException e) {
                String errorMsg = e.getMessage();
                // Extract more meaningful error message
                if (errorMsg != null) {
                    if (errorMsg.contains("403") || errorMsg.contains("Forbidden")) {
                        lastError = "Amazon blocked the request (403 Forbidden). Bot detection may be active.";
                    } else if (errorMsg.contains("429") || errorMsg.contains("Too Many Requests")) {
                        lastError = "Too many requests to Amazon. Please wait before trying again.";
                    } else if (errorMsg.contains("timeout") || errorMsg.contains("Timeout")) {
                        lastError = "Connection timeout. Amazon may be slow to respond.";
                    } else if (errorMsg.contains("UnknownHostException") || errorMsg.contains("www.amazon.com.tr")) {
                        lastError = "Cannot connect to Amazon. Check your internet connection.";
                    } else {
                        lastError = "Connection error: " + errorMsg;
                    }
                } else {
                    lastError = "Connection error: Unknown error";
                }
                log.warn("Connection error for {}, attempt {}: {}", url, attempt + 1, lastError);
                log.debug("Full exception: ", e);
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
        // Method 1: Amazon product name - span#productTitle
        Element productTitle = doc.selectFirst("span#productTitle");
        if (productTitle != null) {
            String name = productTitle.text().trim();
            if (!name.isEmpty()) {
                return name;
            }
        }
        
        // Method 2: h1 with id
        Element h1 = doc.selectFirst("h1.a-size-large");
        if (h1 != null) {
            return h1.text().trim();
        }
        
        // Method 3: General h1 search
        h1 = doc.selectFirst("h1");
        if (h1 != null) {
            return h1.text().trim();
        }
        
        // Method 4: Extract from title
        Element title = doc.selectFirst("title");
        if (title != null) {
            String titleText = title.text();
            if (titleText != null && titleText.contains(":")) {
                return titleText.split(":")[0].trim();
            }
        }
        
        // Method 5: Meta og:title
        Element ogTitle = doc.selectFirst("meta[property=og:title]");
        if (ogTitle != null) {
            String content = ogTitle.attr("content");
            if (content != null && !content.isEmpty()) {
                return content.trim();
            }
        }
        
        return null;
    }
    
    private ProductStatus checkStockStatus(Document doc) {
        // Method 1: Availability check (Amazon'un ana stok kontrolü)
        Element availability = doc.selectFirst("div#availability, span#availability, div#availabilityString");
        if (availability != null) {
            String text = availability.text().toLowerCase();
            if (text.contains("stokta") || text.contains("kargoda") || text.contains("teslim") ||
                text.contains("in stock") || text.contains("available")) {
                return ProductStatus.IN_STOCK;
            } else if (text.contains("tükendi") || text.contains("stok yok") || 
                      text.contains("mevcut değil") || text.contains("satışta değil") ||
                      text.contains("currently unavailable") || text.contains("out of stock") ||
                      text.contains("temporarily out of stock")) {
                return ProductStatus.OUT_OF_STOCK;
            }
        }
        
        // Method 2: Add to cart button check
        Element addToCartBtn = doc.selectFirst("input#add-to-cart-button, button#add-to-cart-button, input[name=submit.add-to-cart], button[name=submit.add-to-cart]");
        if (addToCartBtn != null) {
            String value = addToCartBtn.attr("value").toLowerCase();
            String btnText = addToCartBtn.text().toLowerCase();
            if (value.contains("sepete ekle") || value.contains("add to cart") ||
                btnText.contains("sepete ekle") || btnText.contains("add to cart")) {
                // Button varsa ve disabled değilse stokta
                if (!addToCartBtn.hasAttr("disabled") && !addToCartBtn.hasClass("a-button-disabled")) {
                    return ProductStatus.IN_STOCK;
                }
            }
        }
        
        // Method 3: Disabled button check
        Elements disabledButtons = doc.select("input[disabled], button[disabled], input.a-button-disabled, button.a-button-disabled");
        for (Element btn : disabledButtons) {
            String id = btn.id();
            String classes = btn.className().toLowerCase();
            if ((id != null && id.contains("add-to-cart")) ||
                classes.contains("add-to-cart") || classes.contains("disabled")) {
                String text = btn.text().toLowerCase();
                if (text.contains("tükendi") || text.contains("stok yok") ||
                    text.contains("unavailable") || text.contains("out of stock")) {
                    return ProductStatus.OUT_OF_STOCK;
                }
            }
        }
        
        // Method 4: Out of stock messages
        Elements stockElements = doc.select("div, span, p, h1, h2, h3");
        for (Element element : stockElements) {
            String text = element.text().toLowerCase();
            String classes = element.className().toLowerCase();
            if (text.length() < 100 && 
                (text.contains("tükendi") || text.contains("stok yok") || 
                 text.contains("mevcut değil") || text.contains("satışta değil") ||
                 text.contains("currently unavailable") || text.contains("out of stock") ||
                 classes.contains("out-of-stock") || classes.contains("unavailable"))) {
                if (!text.contains("window") && !text.contains("function") && !text.contains("var ")) {
                    return ProductStatus.OUT_OF_STOCK;
                }
            }
        }
        
        return ProductStatus.IN_STOCK;
    }
    
    private Double extractPrice(Document doc) {
        // Method 1: Amazon price structure - span.a-price-whole
        Element priceWhole = doc.selectFirst("span.a-price-whole");
        if (priceWhole != null) {
            String wholeText = priceWhole.text().replace(".", "").replace(",", ".");
            try {
                double price = Double.parseDouble(wholeText);
                // Check for price fraction (cents)
                Element priceFraction = doc.selectFirst("span.a-price-fraction");
                if (priceFraction != null) {
                    String fractionText = priceFraction.text();
                    try {
                        double fraction = Double.parseDouble(fractionText) / 100.0;
                        price += fraction;
                    } catch (NumberFormatException e) {
                        // Ignore
                    }
                }
                log.info("Found price via a-price-whole: {}", price);
                return price;
            } catch (NumberFormatException e) {
                // Continue to next method
            }
        }
        
        // Method 2: span.a-offscreen (hidden price)
        Element offscreenPrice = doc.selectFirst("span.a-offscreen");
        if (offscreenPrice != null) {
            Double price = parsePrice(offscreenPrice.text());
            if (price != null) {
                log.info("Found price via a-offscreen: {}", price);
                return price;
            }
        }
        
        // Method 3: priceBlockDealPrice, priceBlockBuyingPrice
        Element dealPrice = doc.selectFirst("span#priceblock_dealprice, span#priceblock_buyingprice, span#priceblock_ourprice");
        if (dealPrice != null) {
            Double price = parsePrice(dealPrice.text());
            if (price != null) {
                log.info("Found price via priceblock: {}", price);
                return price;
            }
        }
        
        // Method 4: a-price class
        Elements priceElements = doc.select("span.a-price, div.a-price");
        for (Element element : priceElements) {
            Double price = extractPriceFromContainer(element);
            if (price != null) {
                log.info("Found price via a-price class: {}", price);
                return price;
            }
        }
        
        // Method 5: General TL/₺ search
        Elements priceElements2 = doc.select("*:contains(TL), *:contains(₺)");
        for (Element element : priceElements2) {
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
        // Try a-price-whole first
        Element priceWhole = container.selectFirst("span.a-price-whole");
        if (priceWhole != null) {
            String wholeText = priceWhole.text().replace(".", "").replace(",", ".");
            try {
                double price = Double.parseDouble(wholeText);
                Element priceFraction = container.selectFirst("span.a-price-fraction");
                if (priceFraction != null) {
                    String fractionText = priceFraction.text();
                    try {
                        double fraction = Double.parseDouble(fractionText) / 100.0;
                        price += fraction;
                    } catch (NumberFormatException e) {
                        // Ignore
                    }
                }
                return price;
            } catch (NumberFormatException e) {
                // Continue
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
        
        // Try container text directly
        String text = container.text();
        if (text.contains("TL") || text.contains("₺")) {
            return parsePrice(text);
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
