package com.trendyol.bot.service;

import com.trendyol.bot.model.Product;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailNotificationService {
    
    private static final DecimalFormat PRICE_FORMAT = new DecimalFormat("#,##0.00", 
            new DecimalFormatSymbols(Locale.forLanguageTag("tr-TR")));
    
    private final JavaMailSender mailSender;
    
    @Value("${spring.mail.enabled:false}")
    private boolean emailEnabled;
    
    @Value("${spring.mail.from:no-reply@yusufakin.online}")
    private String fromEmail;
    
    public void sendPriceChangeEmail(Product product, Double oldPrice, Double newPrice) {
        if (!emailEnabled || product.getUser().getEmail() == null) {
            return;
        }
        
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(product.getUser().getEmail());
            message.setSubject("📊 Trendyol Fiyat Değişikliği: " + product.getProductName());
            
            double priceDiff = newPrice - oldPrice;
            double percentageChange = Math.abs((priceDiff / oldPrice) * 100);
            String trend = priceDiff > 0 ? "📈 Fiyat Yükseldi" : "📉 Fiyat Düştü";
            
            String emailBody = String.format(
                "%s\n\n" +
                "Ürün: %s\n" +
                "Eski Fiyat: %s TL\n" +
                "Yeni Fiyat: %s TL\n" +
                "Fark: %+.2f TL (%%%.1f)\n\n" +
                "Ürün Linki: %s\n\n" +
                "Trendyol Fiyat Takip Botu",
                trend,
                product.getProductName(),
                PRICE_FORMAT.format(oldPrice),
                PRICE_FORMAT.format(newPrice),
                priceDiff, percentageChange,
                product.getUrl()
            );
            
            message.setText(emailBody);
            mailSender.send(message);
            log.info("Price change email sent to: {}", product.getUser().getEmail());
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", product.getUser().getEmail(), e.getMessage());
        }
    }
    
    public void sendSoldOutEmail(Product product, Double oldPrice) {
        if (!emailEnabled || product.getUser().getEmail() == null) {
            return;
        }
        
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(product.getUser().getEmail());
            message.setSubject("🚫 Ürün Tükendi: " + product.getProductName());
            
            String emailBody = String.format(
                "Ürün Tükendi!\n\n" +
                "Ürün: %s\n" +
                "Eski Fiyat: %s TL\n" +
                "Durum: Stoklar Tükendi\n\n" +
                "Ürün tekrar stokta olduğunda bildirim göndereceğiz.\n\n" +
                "Ürün Linki: %s\n\n" +
                "Trendyol Fiyat Takip Botu",
                product.getProductName(),
                PRICE_FORMAT.format(oldPrice),
                product.getUrl()
            );
            
            message.setText(emailBody);
            mailSender.send(message);
            log.info("Sold out email sent to: {}", product.getUser().getEmail());
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", product.getUser().getEmail(), e.getMessage());
        }
    }
    
    public void sendBackInStockEmail(Product product, Double newPrice) {
        if (!emailEnabled || product.getUser().getEmail() == null) {
            return;
        }
        
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(product.getUser().getEmail());
            message.setSubject("✅ Ürün Tekrar Stokta: " + product.getProductName());
            
            String emailBody = String.format(
                "Ürün Tekrar Stokta!\n\n" +
                "Ürün: %s\n" +
                "Yeni Fiyat: %s TL\n" +
                "Durum: Stokta\n\n" +
                "Ürün Linki: %s\n\n" +
                "Trendyol Fiyat Takip Botu",
                product.getProductName(),
                PRICE_FORMAT.format(newPrice),
                product.getUrl()
            );
            
            message.setText(emailBody);
            mailSender.send(message);
            log.info("Back in stock email sent to: {}", product.getUser().getEmail());
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", product.getUser().getEmail(), e.getMessage());
        }
    }
}
