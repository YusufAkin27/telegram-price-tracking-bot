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
public class TeknosaScraperService {
    
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final Pattern URL_PATTERN = Pattern.compile("https?://(www\\.)?(teknosa\\.com)[^\\s]+");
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
    
    public boolean isValidTeknosaUrl(String url) {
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
        if (url.contains("teknosa.com") && !url.contains("www.")) {
            url = url.replace("teknosa.com", "www.teknosa.com");
        }
        
        return url;
    }
    
    public ScrapedProductInfo scrapeProductInfo(String url) {
        String lastError = null;
        url = normalizeUrl(url);
        
        for (int attempt = 0; attempt < retryCount; attempt++) {
            try {
                log.info("Teknosa scraping attempt {}/{} for {}", attempt + 1, retryCount, url);
                
                if (!isValidTeknosaUrl(url)) {
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, "URL does not belong to Teknosa.com");
                }
                
                if (attempt > 0) {
                    // Longer delay for Cloudflare retries
                    long delay = (long) (Math.pow(2, attempt) * 2000 + random.nextInt(3000) + 2000);
                    log.info("Waiting {}ms before retry...", delay);
                    Thread.sleep(delay);
                } else {
                    // Initial delay - longer for Cloudflare
                    int delay = delayMin + random.nextInt(delayMax - delayMin) + 1000;
                    try {
                        Thread.sleep(delay);
                        log.debug("Added {}ms initial delay", delay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                
                // First, try to get cookies from homepage (helps with Cloudflare)
                org.jsoup.Connection.Response homeResponse = null;
                try {
                    homeResponse = Jsoup.connect("https://www.teknosa.com/")
                            .userAgent(USER_AGENT)
                            .timeout(10000)
                            .method(org.jsoup.Connection.Method.GET)
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,image/apng,*/*;q=0.8")
                            .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
                            .header("Accept-Encoding", "gzip, deflate, br")
                            .header("Connection", "keep-alive")
                            .header("Upgrade-Insecure-Requests", "1")
                            .header("Sec-Fetch-Dest", "document")
                            .header("Sec-Fetch-Mode", "navigate")
                            .header("Sec-Fetch-Site", "none")
                            .header("Sec-Fetch-User", "?1")
                            .header("DNT", "1")
                            .header("sec-ch-ua", "\"Not_A Brand\";v=\"8\", \"Chromium\";v=\"120\", \"Google Chrome\";v=\"120\"")
                            .header("sec-ch-ua-mobile", "?0")
                            .header("sec-ch-ua-platform", "\"Windows\"")
                            .ignoreHttpErrors(true)
                            .execute();
                    
                    // Small delay after getting cookies
                    Thread.sleep(500);
                } catch (Exception e) {
                    log.debug("Could not get cookies from homepage, continuing anyway: {}", e.getMessage());
                }
                
                // Now connect to product page with cookies from homepage
                org.jsoup.Connection connection = Jsoup.connect(url)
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
                        .header("Sec-Fetch-Site", "same-origin")
                        .header("Sec-Fetch-User", "?1")
                        .header("Cache-Control", "max-age=0")
                        .header("Referer", "https://www.teknosa.com/")
                        .header("DNT", "1")
                        .header("sec-ch-ua", "\"Not_A Brand\";v=\"8\", \"Chromium\";v=\"120\", \"Google Chrome\";v=\"120\"")
                        .header("sec-ch-ua-mobile", "?0")
                        .header("sec-ch-ua-platform", "\"Windows\"")
                        .ignoreHttpErrors(true)
                        .ignoreContentType(true);
                
                // Add cookies from homepage if available
                if (homeResponse != null && homeResponse.cookies() != null && !homeResponse.cookies().isEmpty()) {
                    connection.cookies(homeResponse.cookies());
                }
                
                Document doc = connection.get();
                
                // Check for bot detection (Cloudflare, etc.) - EARLY CHECK
                String pageTitle = doc.title();
                String pageText = doc.text().toLowerCase();
                String html = doc.html().toLowerCase();
                
                // Cloudflare detection - check first
                boolean isCloudflare = false;
                if (pageTitle != null && (pageTitle.contains("Attention Required") || 
                    pageTitle.contains("Cloudflare") || pageTitle.contains("Just a moment"))) {
                    isCloudflare = true;
                } else if (html.contains("cloudflare") || html.contains("cf-browser-verification") ||
                          html.contains("checking your browser") || html.contains("challenge-platform")) {
                    isCloudflare = true;
                }
                
                if (isCloudflare) {
                    log.warn("Teknosa Cloudflare bot detection triggered. Page title: {}", pageTitle);
                    lastError = "Cloudflare koruması aktif. Teknosa.com Cloudflare güvenlik sistemi kullanıyor ve otomatik erişim şu anda mümkün değil.";
                    if (attempt < retryCount - 1) {
                        // Longer delay for Cloudflare retries
                        long cloudflareDelay = (long) (Math.pow(2, attempt + 1) * 3000 + random.nextInt(5000) + 3000);
                        log.info("Cloudflare detected, waiting {}ms before retry...", cloudflareDelay);
                        Thread.sleep(cloudflareDelay);
                        continue; // Retry
                    }
                    // Return early with Cloudflare error - don't retry anymore
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, lastError);
                }
                
                // Other bot detection
                if (pageTitle != null && (pageTitle.contains("Sorry") || pageTitle.contains("Blocked") || 
                    pageTitle.contains("Robot") || pageTitle.contains("CAPTCHA") || 
                    pageText.contains("sorry, you have been blocked") ||
                    pageText.contains("you have been blocked") ||
                    pageText.contains("enter the characters you see") || 
                    pageText.contains("unusual traffic") ||
                    pageText.contains("access denied"))) {
                    log.warn("Teknosa bot detection triggered. Page title: {}", pageTitle);
                    lastError = "Teknosa bot detection triggered. Please try again later.";
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                }
                
                // Check HTTP status code
                int statusCode = doc.connection().response().statusCode();
                if (statusCode >= 400 && statusCode < 500) {
                    log.warn("Teknosa returned HTTP {} for URL: {}", statusCode, url);
                    if (statusCode == 403) {
                        // Check if it's Cloudflare
                        if (isCloudflare || (pageTitle != null && (pageTitle.contains("Cloudflare") || pageTitle.contains("Attention Required")))) {
                            lastError = "Teknosa Cloudflare koruması aktif (403 Forbidden). Lütfen daha sonra tekrar deneyin.";
                        } else {
                            lastError = "Teknosa blocked the request (403 Forbidden). Bot detection may be active.";
                        }
                    } else if (statusCode == 429) {
                        lastError = "Too many requests to Teknosa. Please wait before trying again.";
                    } else {
                        lastError = "HTTP " + statusCode + " error from Teknosa";
                    }
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                    // Return early with HTTP error
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, lastError);
                }
                
                // Check if page is empty or invalid
                if (doc.body() == null || doc.body().text().trim().isEmpty()) {
                    log.warn("Teknosa returned empty page for URL: {}", url);
                    lastError = "Teknosa returned empty page. Bot detection may be active.";
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                }
                
                // Extract product name (replaceName class)
                String productName = extractProductName(doc);
                
                // Validate product name - reject bot detection messages
                if (productName != null && (productName.contains("Sorry") || 
                    productName.contains("Blocked") || productName.contains("Robot") ||
                    productName.contains("CAPTCHA") || productName.contains("Cloudflare") ||
                    productName.contains("Attention Required") ||
                    productName.equalsIgnoreCase("Sorry, you have been blocked"))) {
                    log.warn("Product name appears to be a bot detection message: {}", productName);
                    lastError = "Teknosa bot detection triggered. Invalid product name extracted.";
                    if (attempt < retryCount - 1) {
                        continue; // Retry
                    }
                    productName = null; // Don't use invalid name
                }
                
                // Check stock status
                ProductStatus status = checkStockStatus(doc);
                
                if (status == ProductStatus.OUT_OF_STOCK) {
                    log.info("Product is sold out: {}", productName);
                    return new ScrapedProductInfo(productName, 0.0, ProductStatus.OUT_OF_STOCK, "Tükendi");
                }
                
                // Extract price (prc or prc-third class)
                Double price = extractPrice(doc);
                
                if (productName == null || productName.isEmpty()) {
                    return new ScrapedProductInfo(null, null, ProductStatus.IN_STOCK, "Could not extract product name");
                }
                
                if (price == null || price <= 0) {
                    log.warn("Could not extract price for product: {}", productName);
                    return new ScrapedProductInfo(productName, null, ProductStatus.IN_STOCK, "Could not extract price");
                }
                
                log.info("Successfully scraped Teknosa - Product: {}, Price: {} TL", productName, price);
                return new ScrapedProductInfo(productName, price, ProductStatus.IN_STOCK, null);
                
            } catch (IOException e) {
                lastError = "Connection error: " + e.getMessage();
                log.warn("Connection error for {}, attempt {}: {}", url, attempt + 1, e.getMessage());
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
        // Method 1: replaceName class (Teknosa'nın ana ürün adı class'ı)
        Element replaceNameElement = doc.selectFirst(".replaceName, [class*=replaceName]");
        if (replaceNameElement != null) {
            String name = replaceNameElement.text().trim();
            if (isValidProductName(name)) {
                log.info("Found product name via replaceName: {}", name);
                return name;
            }
        }
        
        // Method 2: h1 with product name
        Element h1 = doc.selectFirst("h1.productName, h1.proDetailName, h1[class*=product]");
        if (h1 != null) {
            String name = h1.text().trim();
            if (isValidProductName(name)) {
                log.info("Found product name via h1: {}", name);
                return name;
            }
        }
        
        // Method 3: General h1 search
        h1 = doc.selectFirst("h1");
        if (h1 != null) {
            String name = h1.text().trim();
            if (isValidProductName(name)) {
                log.info("Found product name via general h1: {}", name);
                return name;
            }
        }
        
        // Method 4: Extract from title tag
        Element title = doc.selectFirst("title");
        if (title != null) {
            String titleText = title.text();
            if (titleText != null && titleText.contains("-")) {
                String name = titleText.split("-")[0].trim();
                if (isValidProductName(name) && !name.equalsIgnoreCase("Teknosa")) {
                    log.info("Found product name via title tag: {}", name);
                    return name;
                }
            }
        }
        
        // Method 5: Meta og:title
        Element ogTitle = doc.selectFirst("meta[property=og:title]");
        if (ogTitle != null) {
            String content = ogTitle.attr("content");
            if (content != null && !content.isEmpty()) {
                if (content.contains("-")) {
                    content = content.split("-")[0].trim();
                }
                if (isValidProductName(content) && !content.equalsIgnoreCase("Teknosa")) {
                    log.info("Found product name via og:title: {}", content);
                    return content.trim();
                }
            }
        }
        
        log.warn("Could not extract product name from Teknosa page");
        return null;
    }
    
    private boolean isValidProductName(String name) {
        if (name == null || name.isEmpty() || name.length() < 5) {
            return false;
        }
        
        // Filter out bot detection messages
        String lowerName = name.toLowerCase();
        if (lowerName.contains("sorry") || lowerName.contains("blocked") || 
            lowerName.contains("robot") || lowerName.contains("captcha") ||
            lowerName.contains("access denied") || lowerName.contains("unusual traffic") ||
            lowerName.equals("sorry, you have been blocked")) {
            return false;
        }
        
        return true;
    }
    
    private ProductStatus checkStockStatus(Document doc) {
        // Method 1: Out of stock messages
        Elements stockElements = doc.select("div, span, p, h1, h2, h3, button");
        for (Element element : stockElements) {
            String text = element.text().toLowerCase();
            String classes = element.className().toLowerCase();
            
            // "Tükendi" kontrolü
            if (text.contains("tükendi") || text.contains("stok yok") || 
                text.contains("mevcut değil") || text.contains("satışta değil") ||
                classes.contains("outstock") || classes.contains("out-stock") ||
                classes.contains("tukendi")) {
                if (text.length() < 100 && !text.contains("window") && 
                    !text.contains("function") && !text.contains("var ")) {
                    log.info("Product is out of stock (stock message found: {})", text.substring(0, Math.min(50, text.length())));
                    return ProductStatus.OUT_OF_STOCK;
                }
            }
        }
        
        return ProductStatus.IN_STOCK;
    }
    
    private Double extractPrice(Document doc) {
        // Method 1: prc class (Teknosa'nın ana fiyat class'ı)
        Elements prcElements = doc.select(".prc, [class*=prc]");
        for (Element prc : prcElements) {
            String text = prc.text();
            if (text != null && (text.contains("TL") || text.contains("₺"))) {
                Double price = parsePrice(text);
                if (price != null && price > 0) {
                    log.info("Found price via prc (direct text): {}", price);
                    return price;
                }
            }
            
            Double price = extractPriceFromContainer(prc);
            if (price != null && price > 0) {
                log.info("Found price via prc (container): {}", price);
                return price;
            }
        }
        
        // Method 2: prc-third class
        Elements prcThirdElements = doc.select(".prc-third, [class*=prc-third]");
        for (Element prcThird : prcThirdElements) {
            String text = prcThird.text();
            if (text != null && (text.contains("TL") || text.contains("₺"))) {
                Double price = parsePrice(text);
                if (price != null && price > 0) {
                    log.info("Found price via prc-third (direct text): {}", price);
                    return price;
                }
            }
            
            Double price = extractPriceFromContainer(prcThird);
            if (price != null && price > 0) {
                log.info("Found price via prc-third (container): {}", price);
                return price;
            }
        }
        
        // Method 3: price class variations
        String[] priceSelectors = {
            ".price",
            ".productPrice",
            ".newPrice",
            ".currentPrice",
            "[class*=price]"
        };
        for (String selector : priceSelectors) {
            Element priceElement = doc.selectFirst(selector);
            if (priceElement != null) {
                Double price = extractPriceFromContainer(priceElement);
                if (price != null && price > 0) {
                    log.info("Found price via {}: {}", selector, price);
                    return price;
                }
            }
        }
        
        // Method 4: itemprop="price"
        Element schemaPrice = doc.selectFirst("[itemprop=price]");
        if (schemaPrice != null) {
            String content = schemaPrice.attr("content");
            if (content != null && !content.isEmpty()) {
                Double price = parsePrice(content);
                if (price != null && price > 0) {
                    log.info("Found price via itemprop=price: {}", price);
                    return price;
                }
            }
        }
        
        // Method 5: General TL/₺ search
        Elements priceElements = doc.select("*:contains(TL), *:contains(₺)");
        for (Element element : priceElements) {
            String text = element.text();
            if (text != null && text.length() < 100) {
                Double price = parsePrice(text);
                if (price != null && price >= 0.01 && price <= 100000) {
                    log.info("Found price via general search: {}", price);
                    return price;
                }
            }
        }
        
        log.warn("Could not extract price from Teknosa page");
        return null;
    }
    
    private Double extractPriceFromContainer(Element container) {
        if (container == null) {
            return null;
        }
        
        // Try container text directly first
        String text = container.text();
        if (text != null && (text.contains("TL") || text.contains("₺"))) {
            Double price = parsePrice(text);
            if (price != null && price > 0) {
                return price;
            }
        }
        
        // Try any span/div with TL/₺
        Elements priceElements = container.select("span, div, p, strong, b");
        for (Element element : priceElements) {
            String elementText = element.text();
            if (elementText != null && (elementText.contains("TL") || elementText.contains("₺"))) {
                Double price = parsePrice(elementText);
                if (price != null && price > 0) {
                    return price;
                }
            }
        }
        
        return null;
    }
    
    private Double parsePrice(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        
        // Remove extra whitespace
        text = text.trim();
        
        // Try multiple patterns
        // Pattern 1: "123,45 TL" or "123.45 TL" or "123,45₺"
        Pattern pattern1 = Pattern.compile("(\\d{1,3}(?:[,\\.]\\d{2})?)\\s*(?:TL|₺)");
        Matcher matcher1 = pattern1.matcher(text);
        if (matcher1.find()) {
            try {
                String priceStr = matcher1.group(1).replace(".", "").replace(",", ".");
                double price = Double.parseDouble(priceStr);
                if (price >= 0.01 && price <= 100000) {
                    return price;
                }
            } catch (NumberFormatException e) {
                // Ignore
            }
        }
        
        // Pattern 2: "1234,56" or "1234.56" (without currency)
        Pattern pattern2 = Pattern.compile("(\\d{1,3}(?:[,\\.]\\d{2})?)");
        Matcher matcher2 = pattern2.matcher(text);
        if (matcher2.find()) {
            try {
                String priceStr = matcher2.group(1).replace(".", "").replace(",", ".");
                double price = Double.parseDouble(priceStr);
                // Only accept if it looks like a reasonable price (between 1 and 100000)
                if (price >= 1.0 && price <= 100000) {
                    return price;
                }
            } catch (NumberFormatException e) {
                // Ignore
            }
        }
        
        // Pattern 3: Original pattern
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
    
}
