package com.trendyol.bot.scheduler;

import com.trendyol.bot.service.PriceCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.bots.AbsSender;

@Component
@RequiredArgsConstructor
@Slf4j
public class PriceCheckScheduler {
    
    private final PriceCheckService priceCheckService;
    private AbsSender botInstance;
    
    public void setBotInstance(AbsSender bot) {
        this.botInstance = bot;
    }
    
    @Scheduled(fixedRateString = "${scheduler.price-check-interval:1800000}")
    public void checkPrices() {
        if (botInstance == null) {
            log.warn("Bot instance not set, skipping price check");
            return;
        }
        
        log.info("Scheduled price check started");
        try {
            priceCheckService.checkAllProducts(botInstance);
        } catch (Exception e) {
            log.error("Error in scheduled price check: {}", e.getMessage(), e);
        }
    }
}
