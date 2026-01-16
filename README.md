# Spring Boot Telegram Trendyol Bot

Spring Boot tabanlı Telegram bot projesi. Trendyol ürünlerinin fiyat ve stok takibini yapar.

## Özellikler

- Kullanıcı bazlı ürün takibi
- Otomatik fiyat kontrolü (30 dakikada bir)
- Stok durumu takibi
- Fiyat değişim bildirimleri
- Özelleştirilebilir fiyat değişim eşiği
- PostgreSQL veritabanı desteği

## Gereksinimler

- Java 17+
- Maven 3.6+
- PostgreSQL 12+
- Telegram Bot Token

## Kurulum

1. PostgreSQL veritabanı oluşturun:
```sql
CREATE DATABASE trendyol_bot;
```

2. `application.yml` dosyasını düzenleyin:
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/trendyol_bot
    username: your_username
    password: your_password

telegram:
  bot:
    token: YOUR_BOT_TOKEN
    username: YOUR_BOT_USERNAME
```

3. Projeyi derleyin:
```bash
mvn clean install
```

4. Uygulamayı çalıştırın:
```bash
mvn spring-boot:run
```

## Komutlar

- `/start` - Bot başlatma ve yardım
- `/ekle [URL]` - Ürün ekleme
- `/sil [URL]` - Ürün silme
- `/listele` - Tüm ürünleri listeleme
- `/yenile` - Manuel fiyat kontrolü
- `/threshold [%]` - Fiyat değişim eşiği ayarlama

## Teknolojiler

- Spring Boot 3.2
- PostgreSQL
- TelegramBots
- Jsoup
- Lombok
