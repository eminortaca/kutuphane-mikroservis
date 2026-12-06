# AGENTS.md — Kütüphane Mikroservis Kuralları

Bu dosya, bu depoda çalışan tüm yapay zeka ajanları için bağlayıcı mimari, güvenlik, stil ve doğrulama kurallarını tanımlar.

## 1. Proje Özeti ve Topoloji

- **Yığın:** Java 21, Spring Boot `4.1.1`, Spring Cloud `2025.1.3`, PostgreSQL 16, RabbitMQ 4, React 19 (Vite 6), Docker Compose.
- **Kök POM:** Aggregator `pom.xml` tüm 6 Java modülünü birlikte derler ve test eder.

| Bileşen | Port | Veritabanı | Sorumluluk |
|---|---:|---|---|
| `discovery-server` | `8761` | — | Netflix Eureka servis keşfi |
| `api-gateway` | `8080` | — | Tek giriş noktası (WebFlux), JWT doğrulama, RBAC, CORS, `X-Correlation-Id`, `X-Gateway-Secret` |
| `book-service` | `8081` | `bookdb` | Kitap kataloğu, arama/sayfalama, atomik stok (`/internal/books/**`) |
| `borrowing-service` | `8082` | `borrowingdb` | Ödünç alma/iade/uzatma, gecikme cezası, FIFO rezervasyon, Saga telafisi, RabbitMQ yayını |
| `member-service` | `8083` | `memberdb` | Üye CRUD ve `ACTIVE`/`SUSPENDED` durumu |
| `notification-service` | `8084` | `notificationdb` | RabbitMQ olay dinleyici (`Retry + DLQ`) ve bildirim API'si |
| `frontend` | `5173` | — | React + Vite arayüz (Docker'da Nginx `/api/` → `api-gateway:8080`) |
| `postgres` | `5432` | 4 izole DB | `postgres:16-alpine` (`docker/postgres/init-databases.sql`) |
| `rabbitmq` | `5672` / `15672` | — | `rabbitmq:4-management-alpine` (`kutuphane.borrowing.exchange`) |

> Üretim `docker-compose.yml` dosyasında iç servis portları (`8081–8084`, `5432`, `5672`) dışa kapalıdır. Yalnızca yerel geliştirme için `docker-compose.dev.yml` ile `127.0.0.1`'e açılır.

## 2. Dil, İletişim ve Kod Okunabilirliği

- Tüm kullanıcı açıklamaları, API hata mesajları ve kod içi kısa açıklayıcı yorumlar **Türkçe** yazılır.
- Sahibi bu kodu sonradan **öğrenmek için okuyor**:
  - Açık, kendi kendini anlatan sınıf ve metot isimleri kullan.
  - Gereksiz soyutlama (aşırı factory/strategy katmanı) ve şart olmayan yeni bağımlılık **ekleme**.
  - Sade, abartısız ve doğrudan anlat.
- **Commit mesajları:** `feat:`, `fix:`, `chore:` gibi prefix/etiket **KULLANMA**. Doğrudan ne yapıldığını anlatan kısa, net Türkçe cümle yaz (ör. `Ödünç süresi doğrulaması ve yetki kontrolü eklendi`).
- İstemedikçe `git push` yapma; sadece kullanıcı onay verdiğinde push at.

## 3. Değişmez Mikroservis Kuralları

### 3.1. Domain ve Veri İzolasyonu
- **Database-per-Service:** Hiçbir servis başka bir servisin veritabanına doğrudan bağlanamaz; foreign key yerine yalnızca ID (`bookId`, `memberId`) ve gerekirse denormalize özet alan tutulur.
- **Üretimde H2 YASAK:** Üretim `pom.xml` ve `src/main/**` içinde `h2console` veya runtime `h2` bulunmaz; tüm servisler doğrudan PostgreSQL kullanır. `com.h2database:h2` yalnızca `<scope>test</scope>` ve `src/test/resources/` altında `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE` ile kullanılır.
- `spring.jpa.open-in-view=false` her JPA servisinde korunur.
- Eşzamanlı güncellenen kritik entity'lerde atomik `UPDATE` sorgusu veya `@Version` (Optimistic Locking → `409 Conflict`) kullan.

### 3.2. Güvenlik ve Sır Yönetimi
- **Tek Giriş Kapısı:** Tüm dış istekler `api-gateway` (`:8080`) üzerinden gelir. Arka plan servislerindeki `/api/**` uçları `GatewaySecretFilter` ile `X-Gateway-Secret` doğrular (`member-service` ayrıca iç Feign için `X-Internal-Secret` kabul eder).
- **İç Uçlar Gizli Kalır:** `/internal/**` yolları `api-gateway` içinde **asla** yönlendirilmez ve `X-Internal-Secret` ile korunur.
- **Header Spoofing Koruması:** Gateway, downstream'e geçmeden önce istemciden gelen `X-Auth-*`, `X-Gateway-Secret` ve `X-Internal-Secret` başlıklarını mutlaka temizler (`stripSpoofedHeaders`).
- **IDOR Koruması:** `MEMBER` rolü yalnızca kendi `memberId`'sine ait kayıtları okuyabilir/değiştirebilir. Liste sorgularında Gateway `memberId` parametresini, tekil `/{id}` işlemlerinde ilgili servis `X-Auth-Role` + `X-Auth-Member-Id` başlıklarını kontrol edip aksi halde `403 Forbidden` döner.
- **Sabit-Zamanlı Karşılaştırma:** Token imzası, şifre ve secret karşılaştırmalarında `String.equals` yerine `MessageDigest.isEqual` kullan.
- **Sıfır Hardcoded Secret:** Üretim Java kodu, `application.yml/properties` ve `docker-compose.yml` içinde sabit şifre/secret veya varsayılan secret fallback'i (`:varsayilan-secret`) **bulunmaz**. Tüm gizli değerler kök `.env` dosyasından okunur; şablon `.env.example` güncel tutulur; `.env` **asla** commit edilmez.

### 3.3. Servisler Arası İletişim ve Dayanıklılık
- **Senkron (OpenFeign):** Timeout (`connect`/`read`) ve Resilience4j Circuit Breaker zorunludur. İş kuralı hataları (`404`, `409` — kitap/üye yok, stok yok) `ignoreExceptions` ile devre kesiciyi **attırmamalıdır**.
- **Saga ve Transaction Sınırı:** Yerel çoklu DB yazımları `TransactionTemplate` (veya `@Transactional`) ile atomik yapılır; hata halinde telafi (`compensate*`) çalışır.
- **Asenkron (RabbitMQ):**
  - Olay yayını veritabanı commit **edildikten sonra** yapılır; RabbitMQ hatası `try-catch` ile yakalanır ve ana HTTP işlemini / Saga telafisini **düşürmez**.
  - Exchange: `kutuphane.borrowing.exchange` (`TopicExchange`, durable). Kuyruk: `kutuphane.notification.queue` (`borrowing.#`, durable).
  - Hatalı mesajlar 3 kez üstel bekleme ile tekrar denenir (`1s → 2s → 4s`), yine başarısız olursa `default-requeue-rejected=false` ile `kutuphane.notification.dlx` → `kutuphane.notification.dlq` kuyruğuna düşer.
  - Yeni olay/alan eklerken `borrowing-service` ve `notification-service` `BorrowingEvent` kayıtlarını senkron tut.

### 3.4. API Sözleşmesi ve Hata Yönetimi
- `@Entity` sınıfları controller'dan doğrudan alınmaz ve dönülmez; `record` Response DTO ve `@Valid` Request DTO kullan.
- Tüm hatalar `GlobalExceptionHandler` üzerinden standart `ErrorResponse(status, error, message, timestamp)` yapısıyla döner.
- `POST` → `201 Created` + `Location` başlığı (`PreserveHostHeader` + `server.forward-headers-strategy=framework`), `DELETE` → `204 No Content`, iş kuralı / stok / `@Version` çakışması → `409 Conflict`, yetki hatası → `403 Forbidden`.
- Yeni `GET` uç noktaları veritabanında yazma yan etkisi (side-effect) **oluşturmamalı** ve yeni liste uç noktaları sayfalama (`Pageable` + `X-Total-Count` / `X-Total-Pages`) desteklemelidir.

### 3.5. Gözlemlenebilirlik
- `X-Correlation-Id` tüm HTTP, Feign (`InternalAuthFeignInterceptor`) ve RabbitMQ (`BorrowingEvent.correlationId`) sınırlarında taşınır.
- `MDC.put("correlationId", ...)` yapılan her yerde `try { ... } finally { MDC.remove("correlationId"); }` zorunludur.

### 3.6. Frontend (`frontend/`)
- React 19 + Vite + `lucide-react` yapısını koru; ağır UI framework'ü ekleme.
- Tüm istekler `src/api/client.js` üzerinden `/api/...` göreli yoluyla gider; hata toast'ları backend'in Türkçe `message` alanını ve `X-Correlation-Id` değerini gösterir.
- `MEMBER` rolü için yetkisiz parametreleri (ör. `durationDays`) arayüzde gizle ve isteğe ekleme.

## 4. Bu Projeye Özel Teknik Tuzaklar

1. **Spring Boot 4 / Jackson 3:** Paket adı `com.fasterxml.jackson.*` değil **`tools.jackson.*`** (`tools.jackson.databind.ObjectMapper`, `tools.jackson.core.type.TypeReference`).
2. **Spring AMQP 4:** `Jackson2JsonMessageConverter` değil **`JacksonJsonMessageConverter`** kullan. Farklı servis paketlerinden gelen olayları okumak için consumer'da `converter.setAlwaysConvertToInferredType(true)` zorunludur.
3. **Spring Boot 4 RabbitMQ Retry:** `max-attempts` kullanımdan kalkmıştır; **`spring.rabbitmq.listener.simple.retry.max-retries`** kullan.
4. **PostgreSQL Nullable JPQL:** `LOWER(CONCAT('%', :param, '%'))` içinde `:param` `null` olabiliyorsa PostgreSQL'in `lower(bytea)` hatasını önlemek için **`CAST(:param AS string)`** yaz.
5. **Test İzolasyonu:** Her servisin `src/test/resources/application.*` dosyasında `spring.config.import=` (boş) bırakılır ki testler yerel `.env` ile çakışmasın ve CI'da `.env` olmadan geçsin.
6. **PowerShell Maven Argümanları:** Nokta içeren `-D` bayraklarını tırnak içine al (`"-Dmaven.compiler.showWarnings=true"`).

## 5. Doğrulama ve Hijyen

- Yalnızca değişen modülleri test etmek için: `.\mvnw.cmd -pl <modul1>,<modul2> test`
- Tam doğrulama + Docker JAR paketleme: `.\mvnw.cmd clean package` (backend `Dockerfile`'ları `target/*.jar` kopyalar).
- Frontend doğrulama: `cd frontend && npm run build`
- Compose doğrulama: `docker compose -f docker-compose.yml -f docker-compose.dev.yml config --quiet`
- `target/`, `frontend/node_modules/`, `frontend/dist/`, `.env` **asla** commit edilmez (kök `.gitignore`). `.idea/` dosyalarına gerekmedikçe dokunma.

## 6. Bilinen Teknik Borç / Öncelikli İyileştirme Listesi

Yeni mimari geliştirme istendiğinde öncelik sırası:
- **P0 — Şema Migrasyonu:** `ddl-auto=update` yerine **Flyway** (`V1__...sql`) + sık sorgulanan sütunlarda DB index'leri.
- **P0 — Küçük Bug/Tutarlılıklar:** Gateway'de çift dönen `X-Correlation-Id` yanıt başlığı (`DedupeResponseHeader=X-Correlation-Id RETAIN_FIRST`), `qodana.yaml` `projectJDK: "26"` → `"21"`, `README.md` senkronizasyonu (6 servis, PostgreSQL, RabbitMQ/DLQ, Rezervasyon, React, `.env`).
- **P1 — Dağıtık Tutarlılık:** **Transactional Outbox** (dual-write önleme), `BorrowingEvent` içine `eventId` + `schemaVersion` ve `notification-service`'te **Idempotency** (çift bildirim engeli), `Book`/`Reservation` üzerinde `@Version` veya kilit, `MemberService.deleteMember` öncesi aktif ödünç kontrolü.
- **P1 — Güvenlik & Gateway:** Gateway **Rate Limiting** (özellikle `/api/auth/login`), API versiyonlama (`/api/v1/`), gerçek DB + `BCrypt` kullanıcı doğrulaması, Eureka (`8761`) ve RabbitMQ Management (`15672`) erişim kısıtı.
- **P2 — Gözlemlenebilirlik & Operasyon:** Yapısal JSON loglama, **Micrometer + Prometheus** metrikleri, OpenTelemetry tracing, `ErrorResponse` içine `correlationId`, `GET /api/borrowings` içindeki `markOverdueBorrowings()` yazma yan etkisinin kaldırılması (+ çoklu kopya için `ShedLock`), `member`/`borrowing`/`notification` listelerinde sayfalama.
- **P2 — Test & Konteyner:** **Testcontainers** (gerçek PostgreSQL + RabbitMQ) entegrasyon testleri, multi-stage non-root backend `Dockerfile`'ları, `discovery-server` healthcheck, `server.shutdown=graceful`.
