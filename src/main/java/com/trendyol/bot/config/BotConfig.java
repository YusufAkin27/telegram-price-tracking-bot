package com.trendyol.bot.config;

import com.trendyol.bot.controller.TrendyolBot;
import com.trendyol.bot.scheduler.PriceCheckScheduler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class BotConfig {
    
    private final TrendyolBot trendyolBot;
    private final PriceCheckScheduler priceCheckScheduler;
    
    @Value("${telegram.bot.token}")
    private String botToken;
    
    @Bean
    public TelegramBotsApi telegramBotsApi() {
        TelegramBotsApi botsApi = null;
        boolean botRegistered = false;
        
        try {
            botsApi = new TelegramBotsApi(DefaultBotSession.class);
            
            // Webhook'u temizle (eğer varsa) - hata olsa bile devam et
            try {
                trendyolBot.clearWebhook();
                log.info("Webhook temizlendi (varsa)");
            } catch (Exception webhookEx) {
                String webhookError = webhookEx.getMessage();
                // UnknownHostException veya bağlantı hatalarını görmezden gel
                if (webhookError != null && (
                    webhookError.contains("UnknownHostException") ||
                    webhookError.contains("api.telegram.org") ||
                    webhookError.contains("Connection")
                )) {
                    log.warn("Webhook temizlenemedi (internet bağlantısı yok): {}. Bot kaydı devam ediyor...", 
                        webhookEx.getClass().getSimpleName());
                } else {
                    log.debug("Webhook temizlenirken hata (normal olabilir): {}", webhookEx.getMessage());
                }
            }
            
            botsApi.registerBot(trendyolBot);
            botRegistered = true;
            log.info("✅ Telegram bot başarıyla kaydedildi: {}", trendyolBot.getBotUsername());
            
        } catch (TelegramApiException e) {
            String errorMessage = e.getMessage();
            String fullError = e.toString();
            
            // 409 Conflict hatası - birden fazla bot instance çalışıyor
            if (errorMessage != null && (
                errorMessage.contains("409") || 
                errorMessage.contains("Conflict") ||
                errorMessage.contains("terminated by other getUpdates")
            )) {
                log.error("═══════════════════════════════════════════════════════════");
                log.error("HATA: Birden fazla bot instance çalışıyor!");
                log.error("═══════════════════════════════════════════════════════════");
                log.error("Telegram API aynı bot için aynı anda sadece bir instance'a izin verir.");
                log.error("");
                log.error("ÇÖZÜM:");
                log.error("1. Diğer çalışan bot instance'larını durdurun");
                log.error("2. IDE'de veya terminal'de çalışan diğer uygulamaları kapatın");
                log.error("3. Webhook ayarlıysa, webhook'u temizleyin");
                log.error("4. Uygulamayı yeniden başlatın");
                log.error("═══════════════════════════════════════════════════════════");
            } 
            // İnternet bağlantısı hatası
            else if (fullError != null && (
                fullError.contains("UnknownHostException") ||
                fullError.contains("api.telegram.org") ||
                errorMessage != null && errorMessage.contains("Unable to execute")
            )) {
                log.error("═══════════════════════════════════════════════════════════");
                log.error("HATA: Telegram API'ye bağlanılamıyor!");
                log.error("═══════════════════════════════════════════════════════════");
                log.error("İnternet bağlantınızı kontrol edin.");
                log.error("Telegram API (api.telegram.org) erişilebilir olmalı.");
                log.error("");
                log.error("ÇÖZÜM:");
                log.error("1. İnternet bağlantınızı kontrol edin");
                log.error("2. VPN kullanıyorsanız, Telegram API'ye erişim sağlandığından emin olun");
                log.error("3. Firewall ayarlarını kontrol edin");
                log.error("4. Bağlantı sağlandığında uygulamayı yeniden başlatın");
                log.error("═══════════════════════════════════════════════════════════");
            } 
            // Diğer hatalar
            else {
                log.error("Telegram bot kaydedilirken hata oluştu: {}", errorMessage, e);
                log.warn("Bot kaydı başarısız oldu. İnternet bağlantınızı ve Telegram API erişimini kontrol edin.");
            }
            
            log.warn("⚠️ Uygulama başlatılıyor ancak bot çalışmayacak. Bağlantı sağlandığında uygulamayı yeniden başlatın.");
            
            // Hata durumunda bile TelegramBotsApi instance'ını oluştur
            // Böylece uygulama çökmez
            if (botsApi == null) {
                try {
                    botsApi = new TelegramBotsApi(DefaultBotSession.class);
                } catch (TelegramApiException ex) {
                    log.error("TelegramBotsApi oluşturulamadı: {}", ex.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Beklenmeyen hata bot kaydı sırasında: {}", e.getMessage(), e);
            if (botsApi == null) {
                try {
                    botsApi = new TelegramBotsApi(DefaultBotSession.class);
                } catch (TelegramApiException ex) {
                    log.error("TelegramBotsApi oluşturulamadı: {}", ex.getMessage());
                }
            }
        } finally {
            // Her durumda scheduler'a bot instance'ı set et
            // Böylece bağlantı sağlandığında scheduler çalışabilir
            priceCheckScheduler.setBotInstance(trendyolBot);
            if (botRegistered) {
                log.info("✅ Scheduler'a bot instance set edildi");
            } else {
                log.warn("⚠️ Scheduler'a bot instance set edildi (bot kaydı başarısız, bağlantı sağlandığında çalışacak)");
            }
        }
        
        return botsApi;
    }
}
