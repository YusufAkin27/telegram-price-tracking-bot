package com.trendyol.bot.controller;

import com.trendyol.bot.model.*;
import com.trendyol.bot.service.*;
import com.trendyol.bot.service.FakeDiscountDetectorService.DiscountAnalysis;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class TrendyolBot extends TelegramLongPollingBot {
    
    private static final Pattern TRENDYOL_URL_PATTERN = Pattern.compile(
        "https?://(www\\.)?(trendyol\\.com|ty\\.gl|tyml\\.gl|trendyol-milla\\.com)[^\\s]+"
    );
    private static final Pattern AMAZON_URL_PATTERN = Pattern.compile(
        "https?://(www\\.)?(amazon\\.com\\.tr|amzn\\.to)[^\\s]*"
    );
    private static final Pattern TEKNOSA_URL_PATTERN = Pattern.compile(
        "https?://(www\\.)?(teknosa\\.com)[^\\s]+"
    );
    private static final DecimalFormat PRICE_FORMAT = new DecimalFormat("#,##0.00", 
            new DecimalFormatSymbols(Locale.forLanguageTag("tr-TR")));
    
    private final UserService userService;
    private final ProductService productService;
    private final ScraperService scraperService;
    private final AmazonScraperService amazonScraperService;
    private final TeknosaScraperService teknosaScraperService;
    private final PriceCheckService priceCheckService;
    private final FakeDiscountDetectorService fakeDiscountDetectorService;
    
    @Value("${telegram.bot.token}")
    private String botToken;
    
    @Value("${telegram.bot.username}")
    private String botUsername;
    
    @Override
    public String getBotUsername() {
        return botUsername;
    }
    
    @Override
    public String getBotToken() {
        return botToken;
    }
    

    
    private void handleCommand(User user, Message message, String text) {
        String[] parts = text.split("\\s+", 2);
        String command = parts[0].toLowerCase();
        String args = parts.length > 1 ? parts[1].trim() : "";
        
        try {
            switch (command) {
                case "/start":
                    sendStartMessage(user.getTelegramChatId());
                    break;
                case "/ekle":
                    // URL'yi args'den çıkar veya tüm metinden pattern ile bul
                    String urlToAdd = null;
                    if (!args.isEmpty()) {
                        urlToAdd = extractUrlFromText(args);
                    }
                    if (urlToAdd == null && !text.isEmpty()) {
                        urlToAdd = extractUrlFromText(text);
                    }
                    if (urlToAdd == null) {
                        sendMessage(user.getTelegramChatId(), 
                            "Geçerli bir link bulunamadı.\n\n" +
                            "Desteklenen siteler:\n" +
                            "• Trendyol (trendyol.com, ty.gl, tyml.gl)\n" +
                            "• Amazon (amazon.com.tr, amzn.to)\n" +
                            "• Teknosa (teknosa.com)\n\n" +
                            "Kullanım: /ekle https://www.trendyol.com/...");
                        return;
                    }
                    log.info("Extracted URL for /ekle: {}", urlToAdd);
                    handleAddProduct(user, urlToAdd);
                    break;
                case "/sil":
                    handleRemoveProduct(user, args);
                    break;
                case "/listele":
                    handleListProducts(user);
                    break;
                case "/yenile":
                    handleRefreshPrices(user);
                    break;
                case "/threshold":
                    handleSetThreshold(user, args);
                    break;
                case "/ayarlar":
                    handleSettings(user);
                    break;
                case "/bildirim":
                    handleNotificationPreference(user, args);
                    break;
                case "/email":
                    handleEmailSettings(user, args);
                    break;
                case "/gecmis":
                    handlePriceHistory(user, args);
                    break;
                case "/analiz":
                    handleProductAnalysis(user, args);
                    break;
                case "/stok":
                    handleStockTracking(user, args);
                    break;
                default:
                    sendMessage(user.getTelegramChatId(), "Bilinmeyen komut. /start ile yardım alabilirsiniz.");
            }
        } catch (Exception e) {
            log.error("Error handling command {}: {}", command, e.getMessage(), e);
            sendMessage(user.getTelegramChatId(), "Bir hata oluştu: " + e.getMessage());
        }
    }
    
    private void handleUrlMessage(User user, Message message, String text) {
        // Trendyol URL kontrolü
        Matcher trendyolMatcher = TRENDYOL_URL_PATTERN.matcher(text);
        if (trendyolMatcher.find()) {
            String url = trendyolMatcher.group(0);
            handleAddProduct(user, url);
            return;
        }
        
        // Amazon URL kontrolü
        Matcher amazonMatcher = AMAZON_URL_PATTERN.matcher(text);
        if (amazonMatcher.find()) {
            String url = amazonMatcher.group(0);
            handleAddProduct(user, url);
            return;
        }
        
        // Teknosa URL kontrolü
        Matcher teknosaMatcher = TEKNOSA_URL_PATTERN.matcher(text);
        if (teknosaMatcher.find()) {
            String url = teknosaMatcher.group(0);
            handleAddProduct(user, url);
            return;
        }
        
        // URL bulunamadı, bilgilendirme mesajı gönder
        sendInfoMessage(user.getTelegramChatId());
    }
    
    /**
     * Metinden URL çıkarır (Trendyol, Amazon veya Teknosa)
     */
    private String extractUrlFromText(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        
        text = text.trim();
        log.debug("Extracting URL from text: {}", text);
        
        // Önce Trendyol
        Matcher trendyolMatcher = TRENDYOL_URL_PATTERN.matcher(text);
        if (trendyolMatcher.find()) {
            String url = trendyolMatcher.group(0).trim();
            log.debug("Found Trendyol URL: {}", url);
            return url;
        }
        
        // Sonra Amazon
        Matcher amazonMatcher = AMAZON_URL_PATTERN.matcher(text);
        if (amazonMatcher.find()) {
            String url = amazonMatcher.group(0).trim();
            log.debug("Found Amazon URL: {}", url);
            return url;
        }
        
        // Son olarak Teknosa
        Matcher teknosaMatcher = TEKNOSA_URL_PATTERN.matcher(text);
        if (teknosaMatcher.find()) {
            String url = teknosaMatcher.group(0).trim();
            log.debug("Found Teknosa URL: {}", url);
            return url;
        }
        
        log.debug("No URL found in text: {}", text);
        return null;
    }
    
    private void sendInfoMessage(Long chatId) {
        String message = "ℹ️ <b>Trendyol Fiyat Takip Botu</b>\n\n" +
                "Botu kullanmak için aşağıdaki komutları kullanabilirsiniz:\n\n" +
                "📋 <b>Komutlar:</b>\n" +
                "• <code>/start</code> - Bot hakkında bilgi ve komut listesi\n" +
                "• <code>/ekle [link]</code> - Fiyat takibi için ürün ekle\n" +
                "   Örnek: <code>/ekle https://www.trendyol.com/...</code>\n" +
                "   Örnek: <code>/ekle https://www.amazon.com.tr/...</code>\n" +
                "   Örnek: <code>/ekle https://www.teknosa.com/...</code>\n" +
                "• <code>/sil [link]</code> - Takipten ürün çıkar\n" +
                "• <code>/listele</code> - Takip edilen tüm ürünleri listele\n" +
                "• <code>/yenile</code> - Tüm ürünlerin fiyatlarını kontrol et\n" +
                "• <code>/threshold [yüzde]</code> - Fiyat değişim eşiğini ayarla\n" +
                "• <code>/ayarlar</code> - Kullanıcı ayarlarını görüntüle\n" +
                "• <code>/bildirim [tercih]</code> - Bildirim tercihini ayarla (telegram/email/herikisi)\n" +
                "• <code>/email [adres]</code> - Email adresini ekle/güncelle\n" +
                "• <code>/gecmis [link]</code> - Ürün fiyat geçmişini görüntüle\n" +
                "• <code>/analiz [link]</code> - Ürün indirim analizi (sahte indirim kontrolü)\n" +
                "• <code>/stok [link]</code> - Ürün için stok takibini aç/kapat\n\n" +
                "💡 <b>İpucu:</b> Direkt olarak Trendyol.com, ty.gl, Amazon.com.tr veya Teknosa.com linki göndererek de ürün ekleyebilirsiniz!";
        sendMessage(chatId, message);
    }
    
    private void handleSettings(User user) {
        try {
            StringBuilder message = new StringBuilder("⚙️ <b>Kullanıcı Ayarları</b>\n\n");
            
            message.append("📊 <b>Fiyat Takibi:</b>\n");
            Double threshold = user.getPriceChangeThreshold();
            if (threshold == null) {
                threshold = 5.0;
            }
            message.append(String.format("• Fiyat değişim eşiği: <b>%%%.1f</b>\n", threshold));
            
            Boolean fakeDiscount = user.getFakeDiscountAlert();
            if (fakeDiscount == null) {
                fakeDiscount = true;
            }
            message.append(String.format("• Sahte indirim uyarısı: <b>%s</b>\n", fakeDiscount ? "Açık" : "Kapalı"));
            
            Boolean priceHistory = user.getPriceHistoryEnabled();
            if (priceHistory == null) {
                priceHistory = true;
            }
            message.append(String.format("• Fiyat geçmişi: <b>%s</b>\n\n", priceHistory ? "Açık" : "Kapalı"));
            
            message.append("🔔 <b>Bildirim Tercihi:</b>\n");
            String notificationPref = "Sadece Telegram";
            if (user.getNotificationPreference() != null) {
                notificationPref = switch (user.getNotificationPreference()) {
                    case TELEGRAM_ONLY -> "Sadece Telegram";
                    case EMAIL_ONLY -> "Sadece Email";
                    case BOTH -> "Her ikisi de";
                    case NONE -> "Bildirim yok";
                };
            }
            message.append(String.format("• Tercih: <b>%s</b>\n", notificationPref));
            
            if (user.getEmail() != null && !user.getEmail().isEmpty()) {
                message.append(String.format("• Email: <b>%s</b>\n", user.getEmail()));
            } else {
                message.append("• Email: <b>Ayarlanmamış</b>\n");
            }
            
            message.append("\n📝 <b>Ayarları Değiştirmek İçin:</b>\n");
            message.append("• <code>/threshold [yüzde]</code> - Fiyat eşiği\n");
            message.append("• <code>/bildirim [tercih]</code> - Bildirim tercihi\n");
            message.append("• <code>/email [adres]</code> - Email adresi\n");
            
            sendMessage(user.getTelegramChatId(), message.toString());
        } catch (Exception e) {
            log.error("Error in handleSettings for user {}: {}", user.getTelegramChatId(), e.getMessage(), e);
            sendMessage(user.getTelegramChatId(), 
                "❌ Ayarlar görüntülenirken bir hata oluştu. Lütfen tekrar deneyin.");
        }
    }
    
    private void handleNotificationPreference(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            String currentPref = switch (user.getNotificationPreference()) {
                case TELEGRAM_ONLY -> "Sadece Telegram";
                case EMAIL_ONLY -> "Sadece Email";
                case BOTH -> "Her ikisi de";
                case NONE -> "Bildirim yok";
            };
            sendMessage(user.getTelegramChatId(), 
                "Mevcut bildirim tercihi: <b>" + currentPref + "</b>\n\n" +
                "Tercihi değiştirmek için:\n" +
                "• <code>/bildirim telegram</code> - Sadece Telegram\n" +
                "• <code>/bildirim email</code> - Sadece Email\n" +
                "• <code>/bildirim herikisi</code> - Her ikisi de\n" +
                "• <code>/bildirim yok</code> - Bildirim yok");
            return;
        }
        
        String pref = args.trim().toLowerCase();
        NotificationPreference newPreference;
        
        switch (pref) {
            case "telegram":
                newPreference = NotificationPreference.TELEGRAM_ONLY;
                break;
            case "email":
                newPreference = NotificationPreference.EMAIL_ONLY;
                if (user.getEmail() == null || user.getEmail().isEmpty()) {
                    sendMessage(user.getTelegramChatId(), 
                        "❌ Email tercihi için önce email adresinizi eklemeniz gerekiyor.\n" +
                        "<code>/email [adres]</code> komutu ile email ekleyin.");
                    return;
                }
                break;
            case "herikisi":
            case "both":
                newPreference = NotificationPreference.BOTH;
                if (user.getEmail() == null || user.getEmail().isEmpty()) {
                    sendMessage(user.getTelegramChatId(), 
                        "❌ Her ikisi tercihi için önce email adresinizi eklemeniz gerekiyor.\n" +
                        "<code>/email [adres]</code> komutu ile email ekleyin.");
                    return;
                }
                break;
            case "yok":
            case "none":
                newPreference = NotificationPreference.NONE;
                break;
            default:
                sendMessage(user.getTelegramChatId(), 
                    "❌ Geçersiz tercih. Kullanım: /bildirim [telegram/email/herikisi/yok]");
                return;
        }
        
        userService.updateNotificationPreference(user, newPreference);
        String prefText = switch (newPreference) {
            case TELEGRAM_ONLY -> "Sadece Telegram";
            case EMAIL_ONLY -> "Sadece Email";
            case BOTH -> "Her ikisi de";
            case NONE -> "Bildirim yok";
        };
        sendMessage(user.getTelegramChatId(), 
            "✅ Bildirim tercihi başarıyla güncellendi!\n\n" +
            "Yeni tercih: <b>" + prefText + "</b>");
    }
    
    private void handleEmailSettings(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            if (user.getEmail() != null && !user.getEmail().isEmpty()) {
                sendMessage(user.getTelegramChatId(), 
                    "Mevcut email: <b>" + user.getEmail() + "</b>\n\n" +
                    "Email değiştirmek için: /email [yeni_email]");
            } else {
                sendMessage(user.getTelegramChatId(), 
                    "Email adresi ayarlanmamış.\n\n" +
                    "Email eklemek için: /email [email_adresi]\n" +
                    "Örnek: /email kullanici@example.com");
            }
            return;
        }
        
        String email = args.trim();
        // Basit email validasyonu
        if (!email.contains("@") || !email.contains(".")) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Geçersiz email formatı. Lütfen geçerli bir email adresi girin.\n" +
                "Örnek: /email kullanici@example.com");
            return;
        }
        
        userService.updateEmail(user, email);
        sendMessage(user.getTelegramChatId(), 
            "✅ Email adresi başarıyla güncellendi!\n\n" +
            "Yeni email: <b>" + email + "</b>\n\n" +
            "Email bildirimlerini aktif etmek için: /bildirim email veya /bildirim herikisi");
    }
    
    private void handlePriceHistory(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün linki gerekli.\n\n" +
                "Kullanım: /gecmis [link]\n" +
                "Örnek: /gecmis https://www.trendyol.com/...\n" +
                "Örnek: /gecmis https://www.amazon.com.tr/...\n" +
                "Örnek: /gecmis https://www.teknosa.com/...");
            return;
        }
        
        // URL'yi çıkar ve normalize et
        String url = extractUrlFromText(args);
        if (url == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Geçerli bir link bulunamadı.\n\n" +
                "Desteklenen siteler:\n" +
                "• Trendyol (trendyol.com, ty.gl, tyml.gl)\n" +
                "• Amazon (amazon.com.tr, amzn.to)\n" +
                "• Teknosa (teknosa.com)");
            return;
        }
        
        // URL'yi normalize et
        String normalizedUrl = url;
        if (scraperService.isValidTrendyolUrl(url)) {
            normalizedUrl = scraperService.normalizeUrl(url);
        } else if (amazonScraperService.isValidAmazonUrl(url)) {
            normalizedUrl = amazonScraperService.normalizeUrl(url);
        } else if (teknosaScraperService.isValidTeknosaUrl(url)) {
            normalizedUrl = teknosaScraperService.normalizeUrl(url);
        }
        
        Product product = productService.getProductByUrl(user, normalizedUrl);
        
        if (product == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün bulunamadı. Lütfen takip ettiğiniz bir ürünün linkini girin.");
            return;
        }
        
        List<PriceHistory> history = productService.getPriceHistory(product);
        
        if (history.isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "📊 <b>" + product.getProductName() + "</b>\n\n" +
                "Henüz fiyat geçmişi kaydı bulunmamaktadır.");
            return;
        }
        
        StringBuilder message = new StringBuilder("📊 <b>Fiyat Geçmişi</b>\n\n");
        message.append("Ürün: <b>").append(product.getProductName()).append("</b>\n\n");
        
        // Son 10 kaydı göster
        int limit = Math.min(10, history.size());
        for (int i = 0; i < limit; i++) {
            PriceHistory ph = history.get(i);
            String statusEmoji = ph.getStatus() == ProductStatus.IN_STOCK ? "✅" : "🚫";
            message.append(String.format("%s <b>%s TL</b> - %s\n", 
                statusEmoji, 
                PRICE_FORMAT.format(ph.getPrice()),
                ph.getRecordedAt().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))));
        }
        
        if (history.size() > 10) {
            message.append(String.format("\n... ve %d kayıt daha", history.size() - 10));
        }
        
        message.append("\n\n<a href=\"").append(product.getUrl()).append("\">Ürüne Git</a>");
        
        sendMessage(user.getTelegramChatId(), message.toString());
    }
    
    private void handleProductAnalysis(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün linki gerekli.\n\n" +
                "Kullanım: /analiz [link]\n" +
                "Örnek: /analiz https://www.trendyol.com/...\n" +
                "Örnek: /analiz https://www.amazon.com.tr/...\n" +
                "Örnek: /analiz https://www.teknosa.com/...");
            return;
        }
        
        // URL'yi çıkar ve normalize et
        String url = extractUrlFromText(args);
        if (url == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Geçerli bir link bulunamadı.\n\n" +
                "Desteklenen siteler:\n" +
                "• Trendyol (trendyol.com, ty.gl, tyml.gl)\n" +
                "• Amazon (amazon.com.tr, amzn.to)\n" +
                "• Teknosa (teknosa.com)");
            return;
        }
        
        // URL'yi normalize et
        String normalizedUrl = url;
        if (scraperService.isValidTrendyolUrl(url)) {
            normalizedUrl = scraperService.normalizeUrl(url);
        } else if (amazonScraperService.isValidAmazonUrl(url)) {
            normalizedUrl = amazonScraperService.normalizeUrl(url);
        } else if (teknosaScraperService.isValidTeknosaUrl(url)) {
            normalizedUrl = teknosaScraperService.normalizeUrl(url);
        }
        
        Product product = productService.getProductByUrl(user, normalizedUrl);
        
        if (product == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün bulunamadı. Lütfen takip ettiğiniz bir ürünün linkini girin.");
            return;
        }
        
        // Fiyat analizi yap
        DiscountAnalysis analysis = fakeDiscountDetectorService.analyzeDiscount(product, product.getCurrentPrice());
        
        StringBuilder message = new StringBuilder("🔍 <b>İndirim Analizi</b>\n\n");
        message.append("Ürün: <b>").append(product.getProductName()).append("</b>\n\n");
        
        if (analysis.getConfidence() == 0.0) {
            message.append(analysis.getAnalysis());
        } else {
            message.append(analysis.getAnalysis());
            message.append(String.format("\n\n📈 <b>İstatistikler:</b>\n"));
            message.append(String.format("• En yüksek fiyat: <b>%s TL</b>\n", PRICE_FORMAT.format(analysis.getMaxPrice())));
            message.append(String.format("• En düşük fiyat: <b>%s TL</b>\n", PRICE_FORMAT.format(analysis.getMinPrice())));
            message.append(String.format("• Ortalama fiyat: <b>%s TL</b>\n", PRICE_FORMAT.format(analysis.getAvgPrice())));
            message.append(String.format("• Mevcut fiyat: <b>%s TL</b>\n", PRICE_FORMAT.format(analysis.getCurrentPrice())));
            message.append(String.format("• Güven seviyesi: <b>%%%.1f</b>\n", analysis.getConfidence()));
        }
        
        message.append("\n<a href=\"").append(product.getUrl()).append("\">Ürüne Git</a>");
        
        sendMessage(user.getTelegramChatId(), message.toString());
    }
    
    private void handleStockTracking(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün linki gerekli.\n\n" +
                "Kullanım: /stok [link]\n" +
                "Örnek: /stok https://www.trendyol.com/...\n" +
                "Örnek: /stok https://www.amazon.com.tr/...\n" +
                "Örnek: /stok https://www.teknosa.com/...\n\n" +
                "Bu komut ile ürün için stok takibini açıp kapatabilirsiniz.\n" +
                "Stok takibi açıkken, ürün stokta olmadığında ve tekrar stokta olduğunda bildirim alırsınız.");
            return;
        }
        
        // URL'yi çıkar ve normalize et
        String url = extractUrlFromText(args);
        if (url == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Geçerli bir link bulunamadı.\n\n" +
                "Desteklenen siteler:\n" +
                "• Trendyol (trendyol.com, ty.gl, tyml.gl)\n" +
                "• Amazon (amazon.com.tr, amzn.to)\n" +
                "• Teknosa (teknosa.com)");
            return;
        }
        
        // URL'yi normalize et
        String normalizedUrl = url;
        if (scraperService.isValidTrendyolUrl(url)) {
            normalizedUrl = scraperService.normalizeUrl(url);
        } else if (amazonScraperService.isValidAmazonUrl(url)) {
            normalizedUrl = amazonScraperService.normalizeUrl(url);
        } else if (teknosaScraperService.isValidTeknosaUrl(url)) {
            normalizedUrl = teknosaScraperService.normalizeUrl(url);
        }
        
        Product product = productService.getProductByUrl(user, normalizedUrl);
        
        if (product == null) {
            sendMessage(user.getTelegramChatId(), 
                "❌ Ürün bulunamadı. Lütfen takip ettiğiniz bir ürünün linkini girin.");
            return;
        }
        
        // Stok takibini aç/kapat
        Boolean currentStatus = product.getStockTrackingEnabled();
        if (currentStatus == null) {
            currentStatus = false;
        }
        
        product.setStockTrackingEnabled(!currentStatus);
        productService.updateProductPrice(product, product.getCurrentPrice(), product.getStatus());
        
        String statusText = !currentStatus ? "açıldı" : "kapatıldı";
        String emoji = !currentStatus ? "✅" : "❌";
        
        StringBuilder message = new StringBuilder();
        message.append(emoji).append(" <b>Stok Takibi ").append(statusText.toUpperCase()).append("</b>\n\n");
        message.append("Ürün: <b>").append(product.getProductName()).append("</b>\n");
        message.append("Stok Takibi: <b>").append(!currentStatus ? "Açık" : "Kapalı").append("</b>\n\n");
        
        if (!currentStatus) {
            message.append("Artık bu ürün için stok takibi yapılacak.\n");
            message.append("Ürün tükendiğinde ve tekrar stokta olduğunda size bildirim gönderilecek.");
        } else {
            message.append("Stok takibi kapatıldı. Artık bu ürün için stok bildirimi almayacaksınız.");
        }
        
        message.append("\n\n<a href=\"").append(product.getUrl()).append("\">Ürüne Git</a>");
        
        sendMessage(user.getTelegramChatId(), message.toString());
    }
    
    private void sendStartMessage(Long chatId) {
        String message = "👋 <b>Merhaba! Trendyol Fiyat Takip Botuna hoş geldiniz!</b>\n\n" +
                "Bu bot ile Trendyol ürünlerinin fiyatlarını takip edebilir, fiyat değişikliklerinden anında haberdar olabilirsiniz.\n\n" +
                "📋 <b>Temel Komutlar:</b>\n" +
                "• <code>/ekle [link]</code> - Fiyat takibi için ürün ekle\n" +
                "• <code>/sil [link]</code> - Takipten ürün çıkar\n" +
                "• <code>/listele</code> - Takip edilen tüm ürünleri listele\n" +
                "• <code>/yenile</code> - Tüm ürünlerin fiyatlarını kontrol et\n\n" +
                "⚙️ <b>Ayarlar:</b>\n" +
                "• <code>/ayarlar</code> - Tüm ayarları görüntüle\n" +
                "• <code>/threshold [yüzde]</code> - Fiyat değişim eşiğini ayarla\n" +
                "• <code>/bildirim [tercih]</code> - Bildirim tercihi (telegram/email/herikisi)\n" +
                "• <code>/email [adres]</code> - Email adresini ekle/güncelle\n\n" +
                "📊 <b>Analiz:</b>\n" +
                "• <code>/gecmis [link]</code> - Ürün fiyat geçmişini görüntüle\n" +
                "• <code>/analiz [link]</code> - Sahte indirim kontrolü\n\n" +
                "📦 <b>Stok Takibi:</b>\n" +
                "• <code>/stok [link]</code> - Ürün için stok takibini aç/kapat\n" +
                "   Stok takibi açıkken, ürün tükendiğinde ve tekrar stokta olduğunda bildirim alırsınız.\n\n" +
                "💡 <b>İpucu:</b> Direkt olarak Trendyol.com, ty.gl, Amazon.com.tr veya Teknosa.com linki göndererek de ürün ekleyebilirsiniz!";
        sendMessage(chatId, message);
    }
    
    private void handleAddProduct(User user, String url) {
        if (url == null || url.trim().isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "Lütfen geçerli bir Trendyol, Amazon veya Teknosa linki ekleyin.\n" +
                "Örnek: /ekle https://www.trendyol.com/...\n" +
                "Örnek: /ekle https://www.amazon.com.tr/...\n" +
                "Örnek: /ekle https://www.teknosa.com/...");
            return;
        }
        
        url = url.trim();
        
        // URL'yi normalize et (her servisin kendi normalize metodunu kullan)
        String normalizedUrl = url;
        if (scraperService.isValidTrendyolUrl(url)) {
            normalizedUrl = scraperService.normalizeUrl(url);
        } else if (amazonScraperService.isValidAmazonUrl(url)) {
            normalizedUrl = amazonScraperService.normalizeUrl(url);
        } else if (teknosaScraperService.isValidTeknosaUrl(url)) {
            normalizedUrl = teknosaScraperService.normalizeUrl(url);
        }
        
        // URL tipini belirle ve doğru servisi kullan
        boolean isTrendyol = scraperService.isValidTrendyolUrl(normalizedUrl);
        boolean isAmazon = amazonScraperService.isValidAmazonUrl(normalizedUrl);
        boolean isTeknosa = teknosaScraperService.isValidTeknosaUrl(normalizedUrl);
        
        if (!isTrendyol && !isAmazon && !isTeknosa) {
            sendMessage(user.getTelegramChatId(), 
                "Geçerli bir link bulunamadı.\n\n" +
                "Desteklenen siteler:\n" +
                "• Trendyol (trendyol.com, ty.gl, tyml.gl)\n" +
                "• Amazon (amazon.com.tr, amzn.to)\n" +
                "• Teknosa (teknosa.com)");
            return;
        }
        
        // Normalize edilmiş URL'yi kullan
        url = normalizedUrl;
        
        SendMessage loadingMsg = new SendMessage();
        loadingMsg.setChatId(user.getTelegramChatId().toString());
        loadingMsg.setText("Ürün bilgileri alınıyor...");
        Message sentMessage = null;
        try {
            sentMessage = execute(loadingMsg);
        } catch (TelegramApiException e) {
            log.warn("Yükleme mesajı gönderilemedi: {}. Ürün ekleme devam ediyor...", e.getMessage());
        }
        
        try {
            log.info("Adding product with URL: {}", url);
            Product product = productService.addProduct(user, url);
            
            String response;
            if (product.getStatus().toString().equals("OUT_OF_STOCK")) {
                response = String.format(
                    "✅ Ürün başarıyla eklendi!\n\n" +
                    "📦 Ürün: %s\n" +
                    "⚠️ Durum: Tükendi\n\n" +
                    "Ürün tekrar stokta olduğunda size bildirim göndereceğim.",
                    product.getProductName()
                );
            } else {
                response = String.format(
                    "✅ Ürün başarıyla eklendi!\n\n" +
                    "📦 Ürün: %s\n" +
                    "💰 Güncel Fiyat: %s TL\n\n" +
                    "Fiyat değiştiğinde size bildirim göndereceğim.",
                    product.getProductName(),
                    PRICE_FORMAT.format(product.getCurrentPrice())
                );
            }
            
            // Mesajı güncelle veya yeni mesaj gönder
            if (sentMessage != null) {
                try {
                    EditMessageText updateMsg = new EditMessageText();
                    updateMsg.setChatId(user.getTelegramChatId().toString());
                    updateMsg.setMessageId(sentMessage.getMessageId());
                    updateMsg.setText(response);
                    updateMsg.setParseMode("HTML");
                    execute(updateMsg);
                } catch (TelegramApiException e) {
                    log.warn("Mesaj güncellenemedi, yeni mesaj gönderiliyor: {}", e.getMessage());
                    sendMessage(user.getTelegramChatId(), response);
                }
            } else {
                sendMessage(user.getTelegramChatId(), response);
            }
        } catch (Exception e) {
            log.error("Ürün eklenirken hata: {}", e.getMessage(), e);
            String errorMsg = "❌ Ürün eklenirken bir hata oluştu.\n\n";
            
            // Hata mesajını kontrol et ve özel mesajlar ekle
            String errorDetail = e.getMessage();
            boolean isCloudflare = false;
            
            if (errorDetail != null) {
                // Cloudflare hatası kontrolü
                if (errorDetail.contains("Cloudflare") || errorDetail.contains("cloudflare")) {
                    isCloudflare = true;
                    errorMsg += "⚠️ <b>Teknosa Cloudflare Koruması</b>\n\n";
                    errorMsg += "Teknosa.com sitesi Cloudflare koruması kullanıyor ve şu anda otomatik ürün ekleme mümkün değil.\n\n";
                    errorMsg += "🔧 <b>Çözüm Önerileri:</b>\n";
                    errorMsg += "• Birkaç saat sonra tekrar deneyin\n";
                    errorMsg += "• Trendyol veya Amazon ürünlerini ekleyebilirsiniz\n";
                    errorMsg += "• Teknosa desteği geçici olarak devre dışı\n\n";
                    errorMsg += "Bu durum Teknosa'nın güvenlik politikasından kaynaklanmaktadır.";
                } else {
                    // Diğer hatalar için normal mesaj
                    if (errorDetail.length() > 100) {
                        errorDetail = errorDetail.substring(0, 100) + "...";
                    }
                    errorMsg += "Hata: " + errorDetail;
                }
            } else {
                errorMsg += "Hata: Bilinmeyen hata";
            }
            
            if (sentMessage != null) {
                try {
                    EditMessageText updateMsg = new EditMessageText();
                    updateMsg.setChatId(user.getTelegramChatId().toString());
                    updateMsg.setMessageId(sentMessage.getMessageId());
                    updateMsg.setText(errorMsg);
                    updateMsg.setParseMode("HTML");
                    execute(updateMsg);
                } catch (TelegramApiException ex) {
                    log.warn("Hata mesajı güncellenemedi, yeni mesaj gönderiliyor: {}", ex.getMessage());
                    sendMessage(user.getTelegramChatId(), errorMsg);
                }
            } else {
                sendMessage(user.getTelegramChatId(), errorMsg);
            }
        }
    }
    
    private void handleRemoveProduct(User user, String url) {
        if (url == null || url.trim().isEmpty()) {
            sendMessage(user.getTelegramChatId(), 
                "Lütfen silmek istediğiniz ürünün Trendyol linkini ekleyin.\nÖrnek: /sil https://www.trendyol.com/...");
            return;
        }
        
        boolean removed = productService.removeProduct(user, url.trim());
        if (removed) {
            sendMessage(user.getTelegramChatId(), "Ürün takipten çıkarıldı.");
        } else {
            sendMessage(user.getTelegramChatId(), "Ürün bulunamadı veya zaten takip edilmiyor.");
        }
    }
    
    private void handleListProducts(User user) {
        List<Product> products = productService.getAllProducts(user);
        
        if (products.isEmpty()) {
            sendMessage(user.getTelegramChatId(), "Henüz takip edilen ürün bulunmamaktadır.");
            return;
        }
        
        StringBuilder message = new StringBuilder("Takip Edilen Ürünler:\n\n");
        
        for (Product product : products) {
            message.append("🔹 <b>").append(product.getProductName()).append("</b>\n");
            
            if (product.getStatus().toString().equals("OUT_OF_STOCK")) {
                message.append("   <b>Tükendi</b>");
                Boolean stockTracking = product.getStockTrackingEnabled();
                if (stockTracking != null && stockTracking) {
                    message.append(" 📦 Stok takibi açık");
                }
                message.append("\n");
            } else {
                double priceDiff = product.getCurrentPrice() - product.getInitialPrice();
                String trend;
                if (priceDiff > 0) {
                    trend = String.format("📈 +%s TL", PRICE_FORMAT.format(priceDiff));
                } else if (priceDiff < 0) {
                    trend = String.format("📉 %s TL", PRICE_FORMAT.format(priceDiff));
                } else {
                    trend = "➡️ Değişim yok";
                }
                
                message.append("   Güncel Fiyat: <b>")
                       .append(PRICE_FORMAT.format(product.getCurrentPrice()))
                       .append(" TL</b> ").append(trend);
                
                Boolean stockTracking = product.getStockTrackingEnabled();
                if (stockTracking != null && stockTracking) {
                    message.append(" 📦 Stok takibi açık");
                }
                message.append("\n");
            }
            
            message.append("   <a href=\"").append(product.getUrl()).append("\">Link</a>\n\n");
        }
        
        sendMessage(user.getTelegramChatId(), message.toString());
    }
    
    private void handleRefreshPrices(User user) {
        SendMessage loadingMsg = new SendMessage();
        loadingMsg.setChatId(user.getTelegramChatId().toString());
        loadingMsg.setText("🔄 Fiyatlar kontrol ediliyor...");
        Message sentMessage = null;
        try {
            sentMessage = execute(loadingMsg);
        } catch (TelegramApiException e) {
            log.error("Error sending loading message: {}", e.getMessage());
        }
        
        try {
            priceCheckService.checkAllProducts(this);
            
            String response = "✅ <b>Fiyat kontrolü tamamlandı</b>\n\n" +
                    "💡 Otomatik kontrol 30 dakikada bir yapılmaktadır.";
            
            if (sentMessage != null) {
                EditMessageText updateMsg = new EditMessageText();
                updateMsg.setChatId(user.getTelegramChatId().toString());
                updateMsg.setMessageId(sentMessage.getMessageId());
                updateMsg.setText(response);
                updateMsg.setParseMode("HTML");
                execute(updateMsg);
            } else {
                sendMessage(user.getTelegramChatId(), response);
            }
        } catch (Exception e) {
            log.error("Error refreshing prices: {}", e.getMessage(), e);
            String errorMsg = "Fiyat kontrolü sırasında bir hata oluştu: " + e.getMessage();
            if (sentMessage != null) {
                EditMessageText updateMsg = new EditMessageText();
                updateMsg.setChatId(user.getTelegramChatId().toString());
                updateMsg.setMessageId(sentMessage.getMessageId());
                updateMsg.setText(errorMsg);
                try {
                    execute(updateMsg);
                } catch (TelegramApiException ex) {
                    log.error("Error updating message: {}", ex.getMessage());
                }
            } else {
                sendMessage(user.getTelegramChatId(), errorMsg);
            }
        }
    }
    
    private void handleSetThreshold(User user, String args) {
        if (args == null || args.trim().isEmpty()) {
            String currentThreshold = String.format("%.1f", user.getPriceChangeThreshold());
            sendMessage(user.getTelegramChatId(), 
                "Mevcut fiyat değişim eşiği: %" + currentThreshold + "\n\n" +
                "Eşiği değiştirmek için: /threshold [yüzde]\n" +
                "Örnek: /threshold 10");
            return;
        }
        
        try {
            double threshold = Double.parseDouble(args.trim());
            
            if (threshold < 0 || threshold > 100) {
                sendMessage(user.getTelegramChatId(), 
                    "Eşik değeri 0-100 arasında olmalıdır.");
                return;
            }
            
            userService.updateThreshold(user, threshold);
            sendMessage(user.getTelegramChatId(), 
                String.format("✅ Fiyat değişim eşiği başarıyla güncellendi!\n\n" +
                    "Yeni eşik: %%%.1f\n\n" +
                    "Artık fiyat değişimi %%%.1f'den fazla olduğunda bildirim alacaksınız.",
                    threshold, threshold));
        } catch (NumberFormatException e) {
            sendMessage(user.getTelegramChatId(), 
                "Geçersiz değer. Lütfen sayısal bir değer girin.\nÖrnek: /threshold 10");
        }
    }
    
    private void sendMessage(Long chatId, String text) {
        sendMessage(chatId, text, 3);
    }
    
    private void sendMessage(Long chatId, String text, int retryCount) {
        for (int attempt = 1; attempt <= retryCount; attempt++) {
            try {
                SendMessage message = new SendMessage();
                message.setChatId(chatId.toString());
                message.setText(text);
                message.setParseMode("HTML");
                message.setDisableWebPagePreview(true);
                execute(message);
                return; // Başarılı, çık
            } catch (TelegramApiException e) {
                String errorMsg = e.getMessage();
                boolean isConnectionError = errorMsg != null && (
                    errorMsg.contains("UnknownHostException") ||
                    errorMsg.contains("api.telegram.org") ||
                    errorMsg.contains("Connection") ||
                    errorMsg.contains("timeout")
                );
                
                if (isConnectionError && attempt < retryCount) {
                    log.warn("Mesaj gönderme hatası (deneme {}/{}): {}. Yeniden deneniyor...", 
                        attempt, retryCount, e.getMessage());
                    try {
                        Thread.sleep(1000 * attempt); // Exponential backoff
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        log.error("Retry bekleme sırasında kesinti: {}", ie.getMessage());
                        return;
                    }
                } else {
                    log.error("Mesaj gönderilemedi (chatId: {}, deneme: {}/{}): {}", 
                        chatId, attempt, retryCount, e.getMessage());
                    if (isConnectionError) {
                        log.error("Telegram API'ye bağlanılamıyor. İnternet bağlantınızı kontrol edin.");
                    }
                    return; // Son deneme başarısız, çık
                }
            } catch (Exception e) {
                log.error("Beklenmeyen hata mesaj gönderilirken (chatId: {}): {}", chatId, e.getMessage(), e);
                return;
            }
        }
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            Message message = update.getMessage();
            Long chatId = message.getChatId();
            String text = message.getText();

            // Get or create user
            User user = userService.getOrCreateUser(
                    chatId,
                    message.getFrom().getUserName(),
                    message.getFrom().getFirstName()
            );

            // Komut kontrolü - eğer komut varsa önce komutu işle
            if (text.startsWith("/")) {
                // Komut var, komut handler'a gönder
                handleCommand(user, message, text);
            } else {
                // Komut yok, URL kontrolü yap
            boolean hasUrl = TRENDYOL_URL_PATTERN.matcher(text).find() ||
                            AMAZON_URL_PATTERN.matcher(text).find() ||
                            TEKNOSA_URL_PATTERN.matcher(text).find();
                
                if (hasUrl) {
                    // Direkt URL gönderilmiş, ürün ekle
                    handleUrlMessage(user, message, text);
                } else {
                    // Ne URL ne komut, bilgilendirme mesajı gönder
                    handleUrlMessage(user, message, text);
                }
            }
        }
    }
}
