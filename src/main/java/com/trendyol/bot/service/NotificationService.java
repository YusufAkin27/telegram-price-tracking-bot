package com.trendyol.bot.service;

import com.trendyol.bot.model.NotificationPreference;
import com.trendyol.bot.model.Product;
import com.trendyol.bot.service.FakeDiscountDetectorService.DiscountAnalysis;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.bots.AbsSender;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {
    
    private static final DecimalFormat PRICE_FORMAT = new DecimalFormat("#,##0.00", 
            new DecimalFormatSymbols(Locale.forLanguageTag("tr-TR")));
    
    @Value("${telegram.bot.username}")
    private String botUsername;
    
    public void sendMessage(AbsSender bot, Long chatId, String message) {
        try {
            SendMessage sendMessage = new SendMessage();
            sendMessage.setChatId(chatId.toString());
            sendMessage.setText(message);
            sendMessage.setParseMode("HTML");
            sendMessage.setDisableWebPagePreview(true);
            
            bot.execute(sendMessage);
            log.info("Message sent to chatId: {}", chatId);
        } catch (TelegramApiException e) {
            log.error("Failed to send message to chatId {}: {}", chatId, e.getMessage());
        }
    }
    
    public void sendPriceChangeNotification(AbsSender bot, Product product, Double oldPrice, Double newPrice) {
        // Bildirim tercihine göre gönder
        if (product.getUser().getNotificationPreference() == NotificationPreference.EMAIL_ONLY ||
            product.getUser().getNotificationPreference() == NotificationPreference.NONE) {
            return; // Telegram bildirimi gönderme
        }
        
        double priceDiff = newPrice - oldPrice;
        double percentageChange = Math.abs((priceDiff / oldPrice) * 100);
        
        String trendEmoji = priceDiff > 0 ? "📈 Fiyat Yükseldi" : "📉 Fiyat Düştü";
        String trendColor = priceDiff > 0 ? "🔴" : "🟢";
        
        String message = String.format(
            "%s <b>%s!</b>\n\n" +
            "<b>%s</b>\n" +
            "Eski Fiyat: <b>%s TL</b>\n" +
            "Yeni Fiyat: <b>%s TL</b>\n" +
            "Fark: <b>%+.2f TL (%%%.1f)</b>\n\n" +
            "<a href=\"%s\">Ürüne Git</a>",
            trendColor, trendEmoji,
            product.getProductName(),
            PRICE_FORMAT.format(oldPrice),
            PRICE_FORMAT.format(newPrice),
            priceDiff, percentageChange,
            product.getUrl()
        );
        
        sendMessage(bot, product.getUser().getTelegramChatId(), message);
    }
    
    public void sendFakeDiscountAlert(AbsSender bot, Product product, Double oldPrice, Double newPrice, DiscountAnalysis analysis) {
        if (product.getUser().getNotificationPreference() == NotificationPreference.EMAIL_ONLY ||
            product.getUser().getNotificationPreference() == NotificationPreference.NONE) {
            return;
        }
        
        String message = String.format(
            "⚠️ <b>SAHTE İNDİRİM UYARISI!</b>\n\n" +
            "<b>%s</b>\n\n" +
            "Eski Fiyat: <b>%s TL</b>\n" +
            "Yeni Fiyat: <b>%s TL</b>\n\n" +
            "%s\n\n" +
            "Güven Seviyesi: <b>%%%.1f</b>\n\n" +
            "<a href=\"%s\">Ürüne Git</a>",
            product.getProductName(),
            PRICE_FORMAT.format(oldPrice),
            PRICE_FORMAT.format(newPrice),
            analysis.getAnalysis(),
            analysis.getConfidence(),
            product.getUrl()
        );
        
        sendMessage(bot, product.getUser().getTelegramChatId(), message);
    }
    
    public void sendSoldOutNotification(AbsSender bot, Product product, Double oldPrice) {
        if (product.getUser().getNotificationPreference() == NotificationPreference.EMAIL_ONLY ||
            product.getUser().getNotificationPreference() == NotificationPreference.NONE) {
            return;
        }
        
        String message = String.format(
            "🚫 <b>Ürün Tükendi!</b>\n\n" +
            "<b>%s</b>\n" +
            "Eski Fiyat: <b>%s TL</b>\n" +
            "Durum: <b>Stoklar Tükendi</b>\n\n" +
            "Ürün tekrar stokta olduğunda bildirim göndereceğim.\n\n" +
            "<a href=\"%s\">Ürüne Git</a>",
            product.getProductName(),
            PRICE_FORMAT.format(oldPrice),
            product.getUrl()
        );
        
        sendMessage(bot, product.getUser().getTelegramChatId(), message);
    }
    
    public void sendBackInStockNotification(AbsSender bot, Product product, Double newPrice) {
        if (product.getUser().getNotificationPreference() == NotificationPreference.EMAIL_ONLY ||
            product.getUser().getNotificationPreference() == NotificationPreference.NONE) {
            return;
        }
        
        String message = String.format(
            "🟢 <b>Ürün Tekrar Stokta!</b>\n\n" +
            "<b>%s</b>\n" +
            "Yeni Fiyat: <b>%s TL</b>\n\n" +
            "<a href=\"%s\">Ürüne Git</a>",
            product.getProductName(),
            PRICE_FORMAT.format(newPrice),
            product.getUrl()
        );
        
        sendMessage(bot, product.getUser().getTelegramChatId(), message);
    }
}
