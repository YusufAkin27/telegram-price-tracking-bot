package com.trendyol.bot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TelegramTrendyolBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(TelegramTrendyolBotApplication.class, args);
    }
}
