# 📚 Kütüphane Yönetim Sistemi — Mikroservis Mimarisi

[![Java CI - Mikroservis Testleri](https://github.com/eminortaca/kutuphane-mikroservis/actions/workflows/ci.yml/badge.svg)](https://github.com/eminortaca/kutuphane-mikroservis/actions/workflows/ci.yml)

Bu proje, **Spring Boot `4.1.1`**, **Spring Cloud `2025.1.3`**, **Python 3.11 / FastAPI**, **PostgreSQL 16 (`pgvector`)**, **Redis 7**, **RabbitMQ 4**, **Liquibase** ve **React 19 (Vite 6 / Nginx)** kullanılarak geliştirilmiş uçtan uca bir **Kütüphane Yönetim Sistemi (Polyglot Mikroservis)** uygulamasıdır. Sistem; kitap envanteri ve stok takibi, üye yönetimi ve BCrypt kimlik doğrulama, ödünç alma/süre uzatma/iade, gecikme cezası tahsilatı, FIFO kitap rezervasyon sırası, asenkron olay tabanlı bildirim süreçleri ve **RAG tabanlı anlamsal AI Kütüphane Asistanı**nı **6 Java mikroservisi**, **1 Python AI mikroservisi** ve **1 React önyüz uygulaması** üzerinden yürütür.

Projede yalnızca CRUD işlemleri değil; gerçek dünya mikroservis mimarilerinde kullanılan **Servis Keşfi (Eureka)**, **Reaktif Tek Giriş Noktası (API Gateway)**, **Merkezi JWT + Refresh Token + DB/BCrypt Doğrulama + RBAC**, **Dağıtık Rate Limiting (Redis Atomik Lua + Bellek Fallback)**, **Redis Cache-Aside (`@Cacheable` / `@CacheEvict`)**, **Çift Katmanlı Gizli Anahtar Koruması (`X-Gateway-Secret`, `X-Internal-Secret`)**, **Devre Kesici (Resilience4j Circuit Breaker)**, **Saga Telafisi (`TransactionTemplate` + Compensation)**, **Transactional Outbox (`outbox_events` + `OutboxRelay`)**, **Atomik Stok Güncellemesi**, **Optimistic Locking (`@Version`)**, **Olay Tabanlı Mimari (RabbitMQ Topic Exchange + Retry + DLQ + `eventId` Idempotency)**, **RAG (`sentence-transformers` + `pgvector` + Gemini API)**, **Liquibase Şema Migrasyonu**, **`non-root` Konteyner + Graceful Shutdown** ve **Uçtan Uca İstek Takibi (`X-Correlation-Id`)** desenleri uygulanmıştır.

---

## 🧭 İçindekiler

1. [Sistem Mimarisi ve Genel Bakış](#-1-sistem-mimarisi-ve-genel-bakış)
2. [Kullanılan Teknolojiler](#-2-kullanılan-teknolojiler)
3. [Mikroservislerin ve Bileşenlerin Detaylı Açıklaması](#-3-mikroservislerin-ve-bileşenlerin-detaylı-açıklaması)
4. [Güvenlik, Gizli Anahtarlar ve İstek Takibi](#-4-güvenlik-gizli-anahtarlar-ve-istek-takibi)
5. [Uygulanan Mikroservis Tasarım Desenleri ve İş Kuralları](#-5-uygulanan-mikroservis-tasarım-desenleri-ve-iş-kuralları)
6. [İş Akışı Diyagramları](#-6-iş-akışı-diyagramları)
7. [Proje Dizin Yapısı](#-7-proje-dizin-yapısı)
8. [Kurulum ve Çalıştırma Rehberi](#-8-kurulum-ve-çalıştırma-rehberi)
9. [API Dokümantasyonu ve Örnek İstekler (cURL)](#-9-api-dokümantasyonu-ve-örnek-istekler-curl)
10. [İzleme, Yönetim ve Dokümantasyon Panelleri](#-10-izleme-yönetim-ve-dokümantasyon-panelleri)
11. [Hata Yönetimi ve HTTP Durum Kodları](#-11-hata-yönetimi-ve-http-durum-kodları)

---

## 🏗️ 1. Sistem Mimarisi ve Genel Bakış

Sistem **6 Java mikroservisi**, **1 Python AI (RAG) mikroservisi**, **React 19 önyüzü**, **PostgreSQL 16 + `pgvector` (5 izole veritabanı)**, **Redis 7** ve **RabbitMQ 4** mesaj kuyruğundan oluşur:

| Bileşen | Port | Veritabanı | Rolü ve Sorumluluğu |
| :--- | :---: | :---: | :--- |
| **`discovery-server`** | `8761` | — | **Netflix Eureka Server** — Tüm Java mikroservislerinin kayıt olduğu ve birbirlerinin adreslerini dinamik olarak çözdüğü servis keşif sunucusu (`healthcheck` + `graceful shutdown`). |
| **`api-gateway`** | `8080` | — | **Spring Cloud Gateway (WebFlux)** — Tek giriş noktası; JWT + Refresh Token + DB Auth (`/api/auth/**`), RBAC, Redis dağıtık Rate Limiting, CORS, `X-Correlation-Id`, `DedupeResponseHeader`, `PreserveHostHeader` ve `X-Gateway-Secret` ekleme. |
| **`book-service`** | `8081` | `PostgreSQL (bookdb)` | Kitap kataloğu, çoklu filtreli arama/sayfalama (`X-Total-Count`, `X-Total-Pages`), kategori/envanter özeti, **Redis Cache-Aside** ve `/internal/books/**` üzerinden atomik stok + AI senkronizasyonu. |
| **`borrowing-service`** | `8082` | `PostgreSQL (borrowingdb)` | Ödünç alma, süre uzatma, gecikme cezası (`lateFee` / `lateFeePaid`), FIFO rezervasyon sırası, Saga telafisi, **Transactional Outbox** (`outbox_events` + `OutboxRelay`), OpenFeign + Resilience4j ve RabbitMQ olay yayını. |
| **`member-service`** | `8083` | `PostgreSQL (memberdb)` | Üye CRUD, sayfalama, `ACTIVE`/`SUSPENDED` durum yönetimi, **DB + BCrypt** kullanıcı doğrulama/kayıt (`/internal/auth/**`) ve silme öncesi aktif ödünç/borç kontrolü (OpenFeign + Resilience4j). |
| **`notification-service`** | `8084` | `PostgreSQL (notificationdb)` | RabbitMQ olay dinleyici (`Retry + DLQ`, `eventId` idempotency) ve sayfalı üye bildirim API'si. |
| **`ai-service`** | `8085` | `PostgreSQL + pgvector (aidb)` | **Python 3.11 + FastAPI** — `paraphrase-multilingual-MiniLM-L12-v2` (384 boyutlu embedding), `pgvector` anlamsal arama, canlı stok grounding ve **Gemini API** veya yerel **Ollama** (`LLM_PROVIDER=auto|ollama|gemini`, ör. `qwen2.5:3b`; `auto` modunda önce Ollama, erişilemezse yedek Gemini) ile RAG kütüphane asistanı. |
| **`frontend`** | `5173` | — | **React 19 + Vite 6 + Lucide React** arayüzü (7 sekme, **AI Asistan** ve üye kayıt akışı dahil). Docker'da Nginx üzerinden `5173:80` portunda yayınlanır ve `/api/` isteklerini `api-gateway:8080`'e yönlendirir. |
| **`postgres`** | `5432` | `5 izole DB` | `pgvector/pgvector:pg16` — `bookdb`, `borrowingdb`, `memberdb`, `notificationdb`, `aidb` (`docker/postgres/init-databases.sql`). |
| **`redis`** | `6379` | — | `redis:7-alpine` (`128mb`, `allkeys-lru`) — `book-service` önbellekleme (`books:byId`, `books:search`, `books:categories`) ve `api-gateway` dağıtık Rate Limiting sayaçları. |
| **`rabbitmq`** | `5672` / `15672` | — | `rabbitmq:4-management-alpine` — `kutuphane.borrowing.exchange` (`TopicExchange`) + `kutuphane.notification.queue` + DLX/DLQ. |

```mermaid
flowchart TB
    Client(["Kullanıcı / Tarayıcı / cURL"])

    subgraph EdgeLayer ["Önyüz ve Giriş Katmanı"]
        FE["Frontend: React 19 + Vite 6 / Nginx (Port: 5173)"]
        GW["API Gateway: Spring Cloud Gateway WebFlux (Port: 8080)"]
    end

    subgraph DiscoveryLayer ["Servis Keşif Katmanı"]
        Eureka["Discovery Server: Netflix Eureka (Port: 8761)"]
    end

    subgraph BusinessLayer ["Mikroservisler (İç Ağ)"]
        BS["Book Service (Port: 8081)"]
        BRS["Borrowing Service (Port: 8082)"]
        MS["Member Service (Port: 8083)"]
        NS["Notification Service (Port: 8084)"]
        AIS["AI Service - Python FastAPI (Port: 8085)"]
    end

    subgraph DataAndMessaging ["Veri, Önbellek ve Mesajlaşma Katmanı"]
        BookDB[("PostgreSQL: bookdb")]
        BorrowDB[("PostgreSQL: borrowingdb")]
        MemberDB[("PostgreSQL: memberdb")]
        NotifDB[("PostgreSQL: notificationdb")]
        AIDB[("PostgreSQL + pgvector: aidb")]
        Redis[("Redis 7: Cache & Rate Limit (6379)")]
        RMQ["RabbitMQ 4: Topic Exchange + Retry + DLQ (5672 / 15672)"]
        Gemini["Google Gemini API (Opsiyonel LLM)"]
    end

    Client -->|"Tarayıcı (UI)"| FE
    FE -->|"/api/** Proxy"| GW
    Client -->|"Doğrudan REST İstekleri (/api/**)"| GW

    GW -->|"Rate Limit (Lua)"| Redis
    GW -->|"/internal/auth/** (X-Internal-Secret)"| MS
    GW -->|"lb://book-service (X-Gateway-Secret)"| BS
    GW -->|"lb://borrowing-service (X-Gateway-Secret + X-Auth-*)"| BRS
    GW -->|"lb://member-service (X-Gateway-Secret + X-Auth-*)"| MS
    GW -->|"lb://notification-service (X-Gateway-Secret + X-Auth-*)"| NS
    GW -->|"/api/ai/** (X-Gateway-Secret)"| AIS

    BRS -->|"OpenFeign + CircuitBreaker (/internal/books/** + X-Internal-Secret)"| BS
    BRS -->|"OpenFeign + CircuitBreaker (/api/members/{id} + X-Internal-Secret)"| MS
    MS -->|"OpenFeign + CircuitBreaker (/internal/borrowings/member/{id}/has-active + X-Internal-Secret)"| BRS
    AIS -->|"HTTP (/internal/books/** + X-Internal-Secret)"| BS

    BRS -->|"OutboxRelay -> Olay Yayını"| RMQ
    RMQ -->|"Olay Tüketimi (DLQ + Idempotency)"| NS
    AIS -->|"Grounded Prompt"| Gemini

    BS --- BookDB
    BS --- Redis
    BRS --- BorrowDB
    MS --- MemberDB
    NS --- NotifDB
    AIS --- AIDB

    GW -.->|"Kayıt ve Adres Çözümleme"| Eureka
    BS -.->|"Kayıt"| Eureka
    BRS -.->|"Kayıt ve Keşif"| Eureka
    MS -.->|"Kayıt ve Keşif"| Eureka
    NS -.->|"Kayıt"| Eureka
```

---

## 🛠️ 2. Kullanılan Teknolojiler

* **Backend (Java):** Java 21, Spring Boot `4.1.1`, Spring Cloud `2025.1.3`
  * **Servis Keşfi:** Spring Cloud Netflix Eureka (`Server` & `Client`)
  * **API Ağ Geçidi:** Spring Cloud Gateway Server (`WebFlux`) + `RateLimitWebFilter`
  * **Servisler Arası İletişim:** Spring Cloud OpenFeign + Spring Cloud LoadBalancer
  * **Dayanıklılık (Fault Tolerance):** Spring Cloud CircuitBreaker (`Resilience4j` CircuitBreaker & TimeLimiter)
  * **Güvenlik:** HS256 JWT + Refresh Token + `BCrypt` (`spring-security-crypto`)
* **AI / RAG Mikroservisi (Python):** Python 3.11, **FastAPI**, `uvicorn`, `httpx`, `psycopg`, **`pgvector`**, **`sentence-transformers`** (`paraphrase-multilingual-MiniLM-L12-v2`, 384 boyut), **Google Gemini API**
* **Veri Erişimi ve Migrasyon:** Spring Data JPA (Hibernate, `ddl-auto=validate`, `open-in-view=false`), **Liquibase** (`db.changelog-master.yaml`)
* **Veritabanı & Önbellek:** **PostgreSQL 16 + `pgvector`** (`pgvector/pgvector:pg16`, servis başına 5 izole veritabanı) ve **Redis 7** (`redis:7-alpine`, `spring-boot-starter-data-redis` & `spring-boot-starter-data-redis-reactive`). *H2 (`com.h2database:h2`) üretimde kullanılmaz; yalnızca `<scope>test</scope>` altında test izolasyonu içindir.*
* **Mesajlaşma (Event-Driven):** **RabbitMQ 4** (`spring-boot-starter-amqp`, `JacksonJsonMessageConverter`) + **Transactional Outbox** (`outbox_events`)
* **JSON (Spring Boot 4 / Jackson 3):** `tools.jackson.*` (`ObjectMapper`)
* **Önyüz (Frontend):** React `19.1`, Vite `6.3`, `lucide-react`, Nginx (`nginx:alpine`)
* **Doğrulama ve API Dokümantasyonu:** Jakarta Bean Validation, Springdoc OpenAPI `3.1.1` (Swagger UI), FastAPI OpenAPI (`/docs`)
* **Test ve Gözlemlenebilirlik:** JUnit 5, Mockito, `pytest`, `@DataJpaTest`, `@WebMvcTest`, `@LiquibaseTest`, Spring Boot Actuator, SLF4J MDC (`X-Correlation-Id`)
* **Derleme ve Konteynerleştirme:** Apache Maven (kök aggregator `pom.xml` + `mvnw`/`mvnw.cmd`), Docker & Docker Compose (`docker-compose.yml` + `docker-compose.dev.yml`), **`non-root` konteynerler** ve **`server.shutdown=graceful`**

---

## 🔍 3. Mikroservislerin ve Bileşenlerin Detaylı Açıklaması

### 3.1. `discovery-server` (Eureka) — Port: `8761`
* `DiscoveryServerApplication.java` (`@EnableEurekaServer`) ile tüm mikroservislerin adres defterini tutar.
* `eureka.client.register-with-eureka=false` ve `eureka.client.fetch-registry=false` ayarlarıyla kendi kendine kayıt olmayı engeller.

### 3.2. `api-gateway` — Port: `8080`
* `spring-cloud-starter-gateway-server-webflux` ile bloklamayan (non-blocking) tek giriş noktasıdır.
* **Rotalar (`application.yml`):**
  * `/api/books/**` → `lb://book-service`
  * `/api/borrowings/**`, `/api/reservations/**` → `lb://borrowing-service`
  * `/api/members/**` → `lb://member-service`
  * `/api/notifications/**` → `lb://notification-service`
  * `/api/ai/**` → `${AI_SERVICE_URI:http://localhost:8085}` (`ai-service`)
  * `/internal/**` için **bilerek rota tanımlanmamıştır** (dışarıdan `404` döner).
* **Kimlik Doğrulama & Hız Sınırı:** `AuthController` (`/api/auth/login`, `/register`, `/refresh`, `/me`) `GatewayAuthClient` ile `member-service` `/internal/auth/**` uçlarından BCrypt doğrulama yapar. `RateLimitWebFilter` ise IP bazlı **Redis atomik Lua** (Redis yoksa otomatik bellek-içi fallback) hız sınırı uygular (`auth: 10/dk`, `api: 120/dk`).
* **Varsayılan Filtreler:** `PreserveHostHeader` (`201 Created` `Location` başlıklarının `localhost:8080` üretmesi için) ve `DedupeResponseHeader=X-Correlation-Id RETAIN_FIRST` (yanıtta çift `X-Correlation-Id` oluşmasını önlemek için).
* **CORS:** `http://localhost:*` için `GET, POST, PUT, DELETE, OPTIONS` ve `exposed-headers: [X-Correlation-Id, X-Total-Count, X-Total-Pages, Location]` tanımlıdır.

### 3.3. `book-service` (Kitap Servisi) — Port: `8081` (`bookdb`)
* **`BookController` (`/api/books`):** Kitap ekleme (`201 Created + Location`), başlık/yazar/kategori bazlı büyük-küçük harf duyarsız arama + sayfalama (`X-Total-Count`, `X-Total-Pages`), tekrarsız kategori listesi (`GET /api/books/categories`), envanter özeti (`GET /api/books/summary`), tekil okuma, güncelleme ve ödünçte kopyası yoksa silme (`204 No Content`).
* **Redis Cache-Aside (`RedisCacheConfig`):** `books:byId` (`300 sn`), `books:search` (`120 sn`) ve `books:categories` (`120 sn`) önbellekleri JSON serileştirme (`JacksonJsonRedisSerializer`) kullanır; ekleme/güncelleme/silme/stok değişimlerinde `@CacheEvict` ile temizlenir. Redis kesintisinde `CacheErrorHandler` hatayı loglayıp PostgreSQL'den devam eder.
* **`InternalBookController` (`/internal/books`):** `GET /internal/books` (AI indeks senkronizasyonu), `GET /{id}`, `PUT /{id}/decrease-stock`, `PUT /{id}/increase-stock` uçlarını sunar; `X-Internal-Secret` doğrulaması zorunludur.
* **`DataSeeder`:** ISBN bazlı idempotent kontrol ile 56 kitaplık Türkçe/İngilizce başlangıç kataloğu yükler.
* **Liquibase:** `001-create-books-table.yaml` ve `002-add-books-indexes.yaml`.

### 3.4. `borrowing-service` (Ödünç Alma ve Rezervasyon Servisi) — Port: `8082` (`borrowingdb`)
* **`BorrowingController` (`/api/borrowings`):** Ödünç alma (`POST`), süre uzatma (`PUT /{id}/renew`), iade (`PUT /{id}/return`), gecikme cezası ödeme onayı (`PUT /{id}/pay-fee`), sayfalı listeleme/filtreleme (`GET ?status=&memberId=&page=&size=`, yazma yan etkisi yok) ve tekil kayıt okuma (`GET /{id}`).
* **`ReservationController` (`/api/reservations`):** Stoğu tükenmiş kitap için FIFO sıraya girme (`POST ?bookId=&memberId=`), sayfalı listeleme (`GET ?status=&memberId=&bookId=&page=&size=`) ve rezervasyon iptali (`PUT /{id}/cancel`).
* **Transactional Outbox (`outbox_events` + `OutboxRelay`):** Ödünç/rezervasyon kayıtlarıyla aynı veritabanı transaction'ında olayı `outbox_events` tablosuna yazar; `OutboxRelay` hem commit sonrası anlık hem de periyodik (`5 sn`) üstel beklemeyle RabbitMQ'ya iletir.
* **`InternalBorrowingController` (`/internal/borrowings`):** `GET /member/{memberId}/has-active` ucuyla `member-service`'e üyenin aktif/gecikmiş ödüncü veya ödenmemiş cezası olup olmadığını (`MemberBorrowingStatusDto`) döner; `X-Internal-Secret` ile korunur.
* **Zamanlanmış Görevler (`@Scheduled(fixedRate = 60000)`):**
  * `BorrowingService.markOverdueBorrowings()`: Teslim tarihi geçmiş kayıtları `OVERDUE` işaretler, `daily-late-fee` (`5.0 TL/gün`) hesaplar ve `BOOK_OVERDUE` olayını outbox'a yazar.
  * `ReservationService.expireNotifiedReservations()`: Bildirim sonrası 48 saat dolan `NOTIFIED` rezervasyonları `EXPIRED` yapıp sıradaki üyeye geçer.
* **Liquibase:** `001-create-borrowing-tables.yaml`, `002-sync-legacy-columns.yaml`, `003-add-borrowing-indexes.yaml`, `004-create-outbox-events-table.yaml`.

### 3.5. `member-service` (Üye Servisi) — Port: `8083` (`memberdb`)
* **`MemberController` (`/api/members`):** Üye ekleme, sayfalı listeleme (`?page=&size=`), tekil okuma, güncelleme, durum değiştirme (`PUT /{id}/status?status=ACTIVE|SUSPENDED`) ve silme (`DELETE /{id}`).
* **`InternalAuthController` (`/internal/auth`):** `/verify` ve `/register` uçlarıyla `api-gateway` için veritabanı + **BCrypt** tabanlı kimlik doğrulama ve yeni üye kaydı sağlar (`X-Internal-Secret` korumalı).
* **Servisler Arası Silme Koruması:** `MemberService.deleteMember(id)`, silmeden önce `BorrowingClient` üzerinden `borrowing-service`'i sorgular; aktif ödünç veya ödenmemiş gecikme cezası varsa `409 Conflict`, `borrowing-service` erişilemezse fail-safe `503 Service Unavailable` döner.
* **`DataSeeder`:** Boş veritabanında demo hesaplarla (`admin`, `librarian`, `member1` → ID `1`, `member2` → ID `2`) eşleşen kullanıcı ve üye kayıtlarını BCrypt şifre hash'iyle oluşturur.
* **Liquibase:** `001-create-members-table.yaml`, `002-add-members-indexes.yaml`, `003-create-users-table.yaml`.

### 3.6. `notification-service` (Bildirim Servisi) — Port: `8084` (`notificationdb`)
* **`BorrowingEventListener`:** `kutuphane.notification.queue` kuyruğundan `BOOK_BORROWED`, `BOOK_RETURNED`, `BOOK_OVERDUE` ve `BOOK_AVAILABLE` olaylarını dinler; olay içindeki `correlationId` değerini SLF4J `MDC`'ye yazar (`try/finally`).
* **`NotificationController` (`/api/notifications`):** Bildirimleri sayfalı listeler (`GET ?memberId=&unreadOnly=true&page=&size=`) ve okundu olarak işaretler (`PUT /{id}/read`).
* **Liquibase:** `001-create-notifications-table.yaml`, `002-add-notifications-indexes.yaml`, `003-add-notification-event-id.yaml`.

### 3.7. `ai-service` (Python FastAPI RAG Servisi) — Port: `8085` (`aidb`)
* **`POST /api/ai/ask` & `GET /api/ai/status`:** Misafirler ve tüm roller için açıktır. Soruyu `paraphrase-multilingual-MiniLM-L12-v2` (384 boyut) ile embedding'e çevirir, `aidb` (`pgvector`) üzerinden en benzer kitapları bulur (`SIMILARITY_THRESHOLD=0.38`), `book-service` `/internal/books/{id}` ucundan canlı stoğu tazeler ve kurallı prompt ile **Google Gemini API** veya yerel **Ollama** üzerinden (`LLM_PROVIDER=auto|ollama|gemini`; `auto` modunda önce yerel Ollama, erişilemezse otomatik yedek Gemini, o da yoksa Türkçe özet fallback) cevap üretir.
* **`POST /api/ai/sync`:** Yalnızca `ADMIN` ve `LIBRARIAN` yetkisindedir; `book-service` `/internal/books` ucundan tüm kataloğu çekip `book_embeddings` tablosunu tek transaction'da günceller.
* **Güvenlik ve İzlenebilirlik:** `GET /health` hariç `/api/**` yollarında sabit-zamanlı `X-Gateway-Secret` kontrolü ve `X-Correlation-Id` middleware içerir.

### 3.8. `frontend` (React 19 + Vite 6 + Nginx) — Port: `5173`
* 7 sekmeli modern tek sayfa uygulaması (`DashboardTab`, `BooksTab`, `BorrowingsTab`, `ReservationsTab`, `MembersTab`, `NotificationsTab`, **`AiAssistantTab`**) + `LoginModal` (giriş + kayıt ol).
* Tüm API çağrıları `frontend/src/api/client.js` üzerinden göreli `/api/...` yollarına gider (`nginx.conf` Docker'da `/api/` yolunu `api-gateway:8080`'e, `vite.config.js` yerelde `http://localhost:8080`'e proxy'ler).
* Canlı **X-Correlation-Id** istek izleme paneli ve otomatik token yenileme (`refresh`) desteği içerir; `MEMBER` rolü için `durationDays` ve yönetim işlemleri arayüzde gizlenir.

---

## 🔐 4. Güvenlik, Gizli Anahtarlar ve İstek Takibi

### 4.1. Ortam Değişkenleri ve Sıfır Hardcoded Secret (`.env` / `.env.example`)
* Üretim Java kodu, `application.yml/properties` ve `docker-compose.yml` dosyalarında **sabit şifre, secret veya fallback değeri (`:varsayilan`) bulunmaz**.
* Tüm gizli anahtarlar kök dizindeki `.env` dosyasından okunur (`.env` `.gitignore` içindedir ve asla commit edilmez). Şablon olarak `.env.example` kullanılır:
  * `JWT_SECRET` (en az 32 karakter HS256 anahtarı), `JWT_EXPIRATION_SECONDS` (`3600`) ve `JWT_REFRESH_EXPIRATION_SECONDS` (`604800`)
  * `RATE_LIMIT_AUTH_PER_MINUTE` (`10`), `RATE_LIMIT_API_PER_MINUTE` (`120`), `RATE_LIMIT_REDIS_ENABLED` (`true`)
  * `GATEWAY_SECRET` (`api-gateway` → arka plan servisleri doğrulaması)
  * `INTERNAL_API_SECRET` (`/internal/**` ve Feign iç servis doğrulaması)
  * `DEMO_ADMIN_PASSWORD`, `DEMO_LIBRARIAN_PASSWORD`, `DEMO_MEMBER1_PASSWORD`, `DEMO_MEMBER2_PASSWORD`
  * `POSTGRES_USER`, `POSTGRES_PASSWORD`, `RABBITMQ_USER`, `RABBITMQ_PASS`, `REDIS_HOST`, `REDIS_PORT`
  * `GEMINI_API_KEY` *(isteğe bağlı, ücretsiz Google AI Studio anahtarı)* ve `GEMINI_MODEL` (`gemini-2.5-flash`)
  * `LLM_PROVIDER` (`auto` | `ollama` | `gemini`; `auto` önce Ollama'yı dener, hata/kapalı durumda otomatik Gemini'ye geçer), `OLLAMA_BASE_URL` (`http://localhost:11434`, Docker'da `http://host.docker.internal:11434`) ve `OLLAMA_MODEL` (`qwen2.5:3b`)

### 4.2. Merkezi JWT Doğrulama, RBAC ve Header Spoofing Koruması
* `AuthController` (`/api/auth/login`, `/api/auth/register`, `/api/auth/refresh`, `/api/auth/me`) ve `JwtService` (standart JDK `HmacSHA256` ile RFC 7519 HS256 access/refresh JWT; şifre ve imza karşılaştırmalarında `BCrypt` ve sabit-zamanlı `MessageDigest.isEqual` kullanılır).
* `JwtAuthGatewayFilter`:
  * `OPTIONS`, `/api/auth/**` ve `/actuator/**` istekleri token olmadan geçer.
  * Katalog okuma (`GET /api/books`, `GET /api/books/**`) ve AI Asistan soru/durum uçları (`POST /api/ai/ask`, `GET /api/ai/status`) herkese açıktır; ancak Gateway yine de sahte başlıkları temizleyip `X-Gateway-Secret` ekler.
  * Diğer tüm `/api/**` uçları (ve `POST /api/ai/sync`) için `Authorization: Bearer <TOKEN>` zorunludur (`401 Unauthorized`).
  * İstemciden gelebilecek sahte `X-Auth-User`, `X-Auth-Role`, `X-Auth-Member-Id`, `X-Gateway-Secret` ve `X-Internal-Secret` başlıkları downstream'e geçmeden önce **`stripSpoofedHeaders`** ile temizlenir.
* **Rol ve IDOR Koruması:**
  * `ADMIN` ve `LIBRARIAN`: Tüm kitap, üye, ödünç, ceza ödeme, rezervasyon, bildirim ve AI indeks güncelleme (`POST /api/ai/sync`) işlemlerine yetkilidir.
  * `MEMBER`:
    * Kitap envanterini değiştiremez (`POST`/`PUT`/`DELETE /api/books/**` → `403`) ve AI indeksini güncelleyemez (`POST /api/ai/sync` → `403`).
    * Üye işlemlerinde yalnızca kendi profilini (`GET /api/members/{kendiMemberId}`) görebilir.
    * Ödünç (`GET`/`POST /api/borrowings`), rezervasyon (`GET`/`POST /api/reservations`) ve bildirim (`GET /api/notifications`) listeleme/oluşturma çağrılarında yalnızca kendi `memberId`'sini gönderebilir; `durationDays` parametresi ve `PUT /api/borrowings/{id}/pay-fee` yalnızca `ADMIN`/`LIBRARIAN` yetkisindedir.
    * Tekil `/{id}` işlemlerinde (`return`, `renew`, `getBorrowingById`, `reservations/{id}/cancel`, `notifications/{id}/read`) ilgili servis de `X-Auth-Role` + `X-Auth-Member-Id` başlıklarını doğrulayarak IDOR'u engeller (`403 Forbidden`).

### 4.3. İç Ağ Güvenliği: `X-Gateway-Secret` ve `X-Internal-Secret`
* **`GatewaySecretFilter`:** 4 arka plan servisinin tamamında `/api/**` yollarını korur; geçerli `X-Gateway-Secret` yoksa `403 Forbidden` döner (`member-service`, `borrowing-service`'in `/api/members/{id}` Feign çağrısı için `X-Internal-Secret` başlığını da kabul eder).
* **`X-Internal-Secret`:** `book-service` (`/internal/books/**`) ve `borrowing-service` (`/internal/borrowings/**`) iç uçları API Gateway'de yönlendirilmez ve doğrudan erişimde `MessageDigest.isEqual` ile `X-Internal-Secret` kontrolü yapar. `InternalAuthFeignInterceptor` bu başlığı Feign çağrılarına otomatik ekler.

### 4.4. Uçtan Uca İstek Takibi (`X-Correlation-Id`)
* Gateway'deki `CorrelationIdWebFilter` her isteğe UUID tabanlı `X-Correlation-Id` atar (varsa gelen başlığı korur) ve hem downstream'e hem istemci yanıtına ekler; `DedupeResponseHeader=X-Correlation-Id RETAIN_FIRST` yanıt başlığının tekil kalmasını sağlar.
* 4 arka plan servisindeki `CorrelationIdFilter`, `MDC.put("correlationId", ...)` ile tüm log satırlarına `[cid=...]` bilgisini işler (`try/finally` ile temizlenir).
* `InternalAuthFeignInterceptor` bu kimliği Feign çağrılarına, `BorrowingEventPublisher` + `BorrowingEventListener` ise RabbitMQ mesajlarına (`BorrowingEvent.correlationId`) taşır.
* Tüm hata yanıtları (`ErrorResponse` ve Gateway hata JSON'ları) `correlationId` alanını içerir.

### 4.5. Üretim (`docker-compose.yml`) vs Geliştirme (`docker-compose.dev.yml`) Ağ İzolasyonu
* **`docker-compose.yml` (Üretim Varsayılanı):** Dış dünyaya yalnızca `frontend` (`5173:80`) ve `api-gateway` (`8080:8080`) açılır. Eureka (`8761`), RabbitMQ yönetimi (`15672`), iç servis portları (`8081–8085`), PostgreSQL (`5432`), Redis (`6379`) ve RabbitMQ AMQP (`5672`) dışa kapalıdır. Tüm servis konteynerleri **`non-root` (`app`)** kullanıcısıyla çalışır ve `server.shutdown=graceful` etkindir.
* **`docker-compose.dev.yml` (Yerel Geliştirme Eklentisi):** `docker compose -f docker-compose.yml -f docker-compose.dev.yml up` ile başlatıldığında `8761`, `15672`, `5432`, `5672`, `6379` ve `8081–8085` portları Swagger UI / Eureka / RabbitMQ / Redis / DB incelemesi için **yalnızca `127.0.0.1` arayüzüne** açılır.

---

## 🧠 5. Uygulanan Mikroservis Tasarım Desenleri ve İş Kuralları

### 1. Database per Service ve Liquibase Şema Yönetimi
Her mikroservis PostgreSQL 16 üzerinde kendi izole veritabanına bağlanır (`bookdb`, `borrowingdb`, `memberdb`, `notificationdb`). Servisler arası foreign key yerine yalnızca ID (`bookId`, `memberId`) ve özet alanlar tutulur. Şemalar ve indeksler **Liquibase** changelog dosyalarıyla yönetilir, Hibernate `validate` modunda çalışır.

### 2. Atomik Stok Güncellemesi (Race Condition Koruması)
`BookRepository.decreaseStockIfAvailable(id)` stok kontrolünü ve düşürmeyi tek bir atomik sorguda yapar:
```sql
UPDATE Book b SET b.stock = b.stock - 1 WHERE b.id = :id AND b.stock > 0
```
Etkilenen satır sayısı `0` ise `OutOfStockException` (`409 Conflict`) fırlatılır; stok asla eksiye düşemez.

### 3. Saga Pattern (`TransactionTemplate` + Telafi) ve Optimistic Locking (`@Version`)
* **Ödünç Alma:** `bookClient.decreaseStock(bookId)` sonrasında `BorrowingService`, ödünç kaydını yazma ve varsa aktif rezervasyonu `FULFILLED` yapma adımlarını `TransactionTemplate` içinde atomik olarak yürütür. Yerel DB işlemi başarısız olursa `compensateIncreaseStock(bookId)` çağrılarak stok geri verilir ve `500 BorrowingFailedException` dönülür.
* **İade Etme:** `bookClient.increaseStock(bookId)` sonrasında `Borrowing` (`RETURNED`, `returnDate`, `lateFee`) + sıradaki ilk `WAITING` rezervasyonu `NOTIFIED` yapma adımları `TransactionTemplate` ile kaydedilir. `Borrowing` üzerindeki `@Version` nedeniyle eşzamanlı iade çakışması (`ObjectOptimisticLockingFailureException` → `409 Conflict`) veya DB hatası oluşursa `compensateDecreaseStock(bookId)` ile telafi uygulanır.
* RabbitMQ olay yayınları (`publishBookBorrowed`, `publishBookReturned`, `publishBookAvailable`) yalnızca veritabanı commit edildikten sonra çalışır ve RabbitMQ erişim hataları Saga telafisini tetiklemez.

### 4. Resilience4j Circuit Breaker (Hem `borrowing-service` Hem `member-service`)
* **Feign Zaman Aşımı:** Her iki serviste `connect-timeout=2000 ms`, `read-timeout=3000 ms`.
* **Devre Kesici (`ResilienceConfig`):** `slidingWindowSize=10`, `minimumNumberOfCalls=5`, `failureRateThreshold=50%`, `waitDurationInOpenState=10s`, `permittedNumberOfCallsInHalfOpenState=3`, `TimeLimiter=4s`.
* **`borrowing-service`:** `BookClientFallbackFactory` ve `MemberClientFallbackFactory` `503` döner; `BookNotFoundException` (`404`), `OutOfStockException` (`409`) ve `MemberNotFoundException` (`404`) `ignoreExceptions` ile devre kesiciyi attırmaz.
* **`member-service`:** `BorrowingClientFallbackFactory` üye silme kontrolünde `borrowing-service` çöktüğünde fail-safe olarak `503 BorrowingServiceUnavailableException` fırlatır; böylece aktif ödüncü/borcu olan üyenin yanlışlıkla silinmesi engellenir.

### 5. Ödünç Kuralları ve Gecikme Cezası Ödeme Takibi (`lateFeePaid`)
* Varsayılan ödünç süresi **`14` gün** (`borrowing.default-duration-days`); `ADMIN`/`LIBRARIAN` `1–60` gün arası `durationDays` verebilir (`MEMBER` verirse `403`).
* Süre uzatma (`PUT /api/borrowings/{id}/renew`): En fazla **`1` kez** ve **`+7` gün** (`borrowing.renew-duration-days`); gecikmiş (`OVERDUE`) veya iade edilmiş kayıtlar uzatılamaz (`409`).
* Bir üye aynı anda en fazla **`3` aktif** kitap ödünç alabilir (`borrowing.max-active-per-member`), aynı kitabı iade etmeden ikinci kez alamaz (`409`), üyeliği `ACTIVE` olmalıdır (`409`).
* Gecikmiş (`OVERDUE`) kitabı veya **ödenmemiş gecikme cezası** (`lateFee > 0` ve `lateFeePaid = false`) bulunan üye yeni kitap ödünç alamaz (`409`).
* Günlük gecikme cezası **`5.0 TL`** (`borrowing.daily-late-fee`). Kitap iade edildikten (`RETURNED`) sonra yalnızca `ADMIN` veya `LIBRARIAN`, `PUT /api/borrowings/{id}/pay-fee` ile cezayı ödendi (`lateFeePaid = true`) olarak işaretler.

### 6. FIFO Rezervasyon, 48 Saat Süre Aşımı (`EXPIRED`) ve Öncelik Koruması
* Yalnızca **stoğu `0`** olan kitaplar için, üyeliği `ACTIVE` olan ve ilgili kitabı halihazırda ödünç almamış/rezerve etmemiş üyeler rezervasyon oluşturabilir (`WAITING`).
* Kitap iade edildiğinde sıradaki en eski (`createdAt ASC`) `WAITING` rezervasyon `NOTIFIED` yapılır, `expiresAt = notifiedAt + 48 saat` (`borrowing.reservation-expiry-hours=48`) atanır ve `BOOK_AVAILABLE` olayı yayınlanır.
* **Öncelik Koruması:** `BorrowingService.borrowBook` aşamasında `NOTIFIED` rezervasyon sayısı kadar stok korunur (`stock <= notifiedCount` ise rezervasyonu olmayan başka bir üye kitabı ödünç alamaz → `409`).
* Rezervasyon sahibi kitabı ödünç aldığında rezervasyon `FULFILLED` olur; iptal ederse (`CANCELLED`) veya `@Scheduled` kontrolünde 48 saat dolarsa (`EXPIRED`), sıra otomatik olarak bir sonraki `WAITING` üyeye geçer.

### 7. Asenkron Bildirimler: Transactional Outbox, RabbitMQ `Retry + DLQ` ve `eventId` Idempotency
* **Transactional Outbox:** `borrowing-service` ödünç/rezervasyon kaydını yazarken aynı DB transaction'ında `outbox_events` tablosuna `PENDING` olay kaydı ekler (`OutboxEventService`). `OutboxRelay` hem commit sonrası anlık hem de periyodik taramayla RabbitMQ'ya iletir; böylece dual-write/olay kaybı engellenir.
* **Topoloji:** `kutuphane.borrowing.exchange` (`TopicExchange`) → `borrowing.#` → `kutuphane.notification.queue` (durable).
* **Yeniden Deneme & DLQ:** İşlenemeyen mesajlar `notification-service` üzerinde üstel bekleme ile **3 kez** (`1s → 2s → 4s`, `spring.rabbitmq.listener.simple.retry.max-retries=3`) tekrar denenir; başarısız kalırsa `default-requeue-rejected=false` ile `kutuphane.notification.dlx` (`notification.dead`) üzerinden **`kutuphane.notification.dlq`** kuyruğuna yönlendirilir.
* **`eventId` + `schemaVersion` Idempotency:** `BorrowingEvent` her olayda `UUID` formatında tekil `eventId` ve `schemaVersion = 1` taşır. `notifications.event_id` sütunu `uk_notifications_event_id` unique kısıtıyla korunur; `NotificationService.createFromEvent` hem ön kontrol hem eşzamanlı `DataIntegrityViolationException` yakalamasıyla yinelenen teslimatlarda ikinci bildirim oluşturulmasını (ve mesajın DLQ'ya düşmesini) engeller.

### 8. Redis Cache-Aside & Dağıtık Rate Limiting
* **Cache-Aside (`book-service`):** `books:byId`, `books:search` ve `books:categories` önbellekleri `@Cacheable` ile RAM'den hızlı servis edilir; yazma/stok metotlarında `@CacheEvict` ile geçersiz kılınır (`cache invalidation`). Redis erişilemezse `CacheErrorHandler` veritabanından kesintisiz devam ettirir.
* **Dağıtık Rate Limiting (`api-gateway`):** `RateLimitWebFilter`, Redis üzerinde atomik Lua scripti (`INCR` + `EXPIRE` + `TTL`, 500 ms timeout) ile IP başına istek sınırı uygular (`429 Too Many Requests` + `Retry-After`); Redis geçici olarak erişilemezse bellek-içi sayaca düşer.

### 9. Polyglot RAG (`ai-service` + `pgvector` + Gemini / Yerel Ollama)
* **Anlamsal Arama & Canlı Stok Grounding:** `ai-service` (`Python / FastAPI`) soruları `paraphrase-multilingual-MiniLM-L12-v2` ile 384 boyutlu vektöre çevirir, `aidb` (`pgvector`) üzerinde kosinüs uzaklığı (`<=>`) ile en yakın kitapları bulur (`threshold >= 0.38`), `book-service` `/internal/books/{id}` ucundan canlı stoğu tazeler ve yalnızca bu gerçek kayıtlara dayalı prompt ile **Gemini API** veya yerel **Ollama** (`LLM_PROVIDER=auto|ollama|gemini`, ör. `qwen2.5:3b`) üzerinden (erişilemezse güvenli Türkçe özet fallback) cevap üretir.

---

## 🔄 6. İş Akışı Diyagramları

### 6.1. Kitap Ödünç Alma, Rezervasyon Önceliği, Saga Telafisi ve Olay Yayını

```mermaid
sequenceDiagram
    autonumber
    actor User as Kullanıcı
    participant GW as API Gateway (8080)
    participant BRS as Borrowing Service (8082)
    participant MS as Member Service (8083)
    participant BS as Book Service (8081)
    participant BorrowDB as borrowingdb
    participant RMQ as RabbitMQ Exchange

    User->>GW: POST /api/borrowings?bookId=1&memberId=1 (Bearer JWT)
    GW->>GW: JWT doğrula, RBAC kontrolü, X-Gateway-Secret + X-Correlation-Id ekle
    GW->>BRS: İsteği Yönlendir (lb://borrowing-service)

    BRS->>MS: GET /api/members/1 (Feign + X-Internal-Secret)
    MS-->>BRS: 200 OK (status=ACTIVE)
    BRS->>BorrowDB: Kuralları kontrol et (max 3, OVERDUE/ödenmemiş ceza yok, aynı kitap yok)
    BRS->>BorrowDB: NOTIFIED rezervasyon öncelik kontrolü

    BRS->>BS: PUT /internal/books/1/decrease-stock (Feign + X-Internal-Secret)
    alt Stok Yok veya Kitap Yok
        BS-->>BRS: 404 Not Found / 409 Conflict
        BRS-->>GW: 404 / 409 ErrorResponse (correlationId)
        GW-->>User: 404 / 409 Hata Yanıtı
    else Stok Atomik Olarak Düşürüldü
        BS-->>BRS: 200 OK (güncel BookDto)
    end

    BRS->>BorrowDB: TransactionTemplate: Borrowing kaydet + varsa rezervasyonu FULFILLED yap
    alt Yerel DB Hatası (Saga Telafi)
        BorrowDB-->>BRS: Exception (Rollback)
        BRS->>BS: PUT /internal/books/1/increase-stock (Telafi)
        BRS-->>GW: 500 BorrowingFailedException
        GW-->>User: 500 İşlem geri alındı
    else Commit Başarılı
        BorrowDB-->>BRS: Kaydedilen Borrowing
        BRS-)RMQ: BOOK_BORROWED olayı (eventId, schemaVersion=1, correlationId)
        BRS-->>GW: 201 Created (BorrowingResponse + Location)
        GW-->>User: 201 Created
    end
```

### 6.2. Devre Kesici (Circuit Breaker) Durum Diyagramı (`borrowing-service` & `member-service`)

```mermaid
stateDiagram-v2
    [*] --> KAPALI
    KAPALI --> ACIK : Son 10 çağrıda (min 5 çağrı) Hata Oranı >= %50 veya Süre > 4sn
    ACIK --> YARI_ACIK : 10 saniye bekleme süresi dolduğunda
    YARI_ACIK --> KAPALI : 3 deneme çağrısı başarılı olursa
    YARI_ACIK --> ACIK : Deneme çağrıları başarısız olursa

    note right of KAPALI
      Normal çalışma durumu.
      borrowing-service içinde 404 (Kitap/Üye yok)
      ve 409 (Stok yok) iş kuralı olduğu için
      hata sayılmaz (ignoreExceptions).
    end note

    note right of ACIK
      Hedef servise istek atılmaz.
      FallbackFactory anında 503 Service Unavailable döner.
    end note
```

---

## 📂 7. Proje Dizin Yapısı

```text
kutuphane-mikroservis/
├── .github/workflows/
│   └── ci.yml                               # Java 21 Maven testleri + Frontend Node 22 build CI
├── docker/postgres/
│   └── init-databases.sql                   # PostgreSQL içinde memberdb, borrowingdb, notificationdb, aidb (+ pgvector) oluşturur
├── discovery-server/                        # Eureka Server (Port: 8761)
│   ├── src/main/java/com/kutuphane/discoveryserver/DiscoveryServerApplication.java
│   ├── src/main/resources/application.properties
│   ├── Dockerfile
│   └── pom.xml
├── api-gateway/                             # Spring Cloud Gateway WebFlux (Port: 8080)
│   ├── src/main/java/com/kutuphane/apigateway/
│   │   ├── config/CorrelationIdWebFilter.java
│   │   ├── security/ (AuthController, GatewayAuthClient, JwtAuthGatewayFilter, JwtService, JwtUser, RateLimitWebFilter, InvalidTokenException)
│   │   └── ApiGatewayApplication.java
│   ├── src/main/resources/application.yml
│   ├── Dockerfile
│   └── pom.xml
├── book-service/                            # Kitap Mikroservisi (Port: 8081, bookdb)
│   ├── src/main/java/com/kutuphane/bookservice/
│   │   ├── config/ (CorrelationIdFilter, DataSeeder, GatewaySecretFilter, RedisCacheConfig)
│   │   ├── controller/ (BookController, InternalBookController)
│   │   ├── dto/ (BookRequest, BookResponse, BookPageResponse, BookSummaryResponse)
│   │   ├── entity/Book.java
│   │   ├── exception/ (ErrorResponse, GlobalExceptionHandler, Book*, DuplicateIsbn*, OutOfStock*, InternalAccessDenied*)
│   │   ├── repository/BookRepository.java
│   │   ├── service/BookService.java
│   │   └── BookServiceApplication.java
│   ├── src/main/resources/
│   │   ├── db/changelog/ (db.changelog-master.yaml, changes/001..002)
│   │   └── application.properties
│   ├── Dockerfile
│   └── pom.xml
├── borrowing-service/                       # Ödünç & Rezervasyon Mikroservisi (Port: 8082, borrowingdb)
│   ├── src/main/java/com/kutuphane/borrowingservice/
│   │   ├── client/ (BookClient*, MemberClient*, InternalAuthFeignInterceptor)
│   │   ├── config/ (CorrelationIdFilter, GatewaySecretFilter, RabbitMqConfig, ResilienceConfig)
│   │   ├── controller/ (BorrowingController, ReservationController, InternalBorrowingController)
│   │   ├── dto/ (BookDto, MemberDto, BorrowingResponse, ReservationResponse, MemberBorrowingStatusDto)
│   │   ├── entity/ (Borrowing, BorrowingStatus, Reservation, ReservationStatus)
│   │   ├── event/ (BorrowingEvent, BorrowingEventPublisher, BorrowingEventType)
│   │   ├── outbox/ (OutboxEvent, OutboxEventRepository, OutboxEventService, OutboxEventStatus, OutboxRelay)
│   │   ├── exception/ (ErrorResponse, GlobalExceptionHandler, ...)
│   │   ├── repository/ (BorrowingRepository, ReservationRepository)
│   │   ├── service/ (BorrowingService, ReservationService)
│   │   └── BorrowingServiceApplication.java
│   ├── src/main/resources/
│   │   ├── db/changelog/ (db.changelog-master.yaml, changes/001..004)
│   │   └── application.properties
│   ├── Dockerfile
│   └── pom.xml
├── member-service/                          # Üye Mikroservisi (Port: 8083, memberdb)
│   ├── src/main/java/com/kutuphane/memberservice/
│   │   ├── client/ (BorrowingClient, BorrowingClientFallbackFactory, InternalAuthFeignInterceptor)
│   │   ├── config/ (CorrelationIdFilter, DataSeeder, GatewaySecretFilter, ResilienceConfig, SecurityCryptoConfig)
│   │   ├── controller/ (MemberController, InternalAuthController)
│   │   ├── dto/ (AuthRegisterRequest, AuthUserDto, AuthVerifyRequest, MemberRequest, MemberResponse, MemberBorrowingStatusDto)
│   │   ├── entity/ (Member, MemberStatus, UserAccount, UserRole)
│   │   ├── exception/ (ErrorResponse, GlobalExceptionHandler, Member*, DuplicateEmail*, BorrowingServiceUnavailable*, ...)
│   │   ├── repository/ (MemberRepository, UserAccountRepository)
│   │   ├── service/ (AuthService, MemberService)
│   │   └── MemberServiceApplication.java
│   ├── src/main/resources/
│   │   ├── db/changelog/ (db.changelog-master.yaml, changes/001..003)
│   │   └── application.properties
│   ├── Dockerfile
│   └── pom.xml
├── notification-service/                    # Bildirim Mikroservisi (Port: 8084, notificationdb)
│   ├── src/main/java/com/kutuphane/notificationservice/
│   │   ├── config/ (CorrelationIdFilter, GatewaySecretFilter, RabbitMqConfig)
│   │   ├── controller/NotificationController.java
│   │   ├── dto/NotificationResponse.java
│   │   ├── entity/ (Notification, NotificationType)
│   │   ├── event/ (BorrowingEvent, BorrowingEventListener)
│   │   ├── exception/ (ErrorResponse, GlobalExceptionHandler, Notification*)
│   │   ├── repository/NotificationRepository.java
│   │   ├── service/NotificationService.java
│   │   └── NotificationServiceApplication.java
│   ├── src/main/resources/
│   │   ├── db/changelog/ (db.changelog-master.yaml, changes/001..003)
│   │   └── application.properties
│   ├── Dockerfile
│   └── pom.xml
├── ai-service/                              # Python FastAPI RAG Servisi (Port: 8085, aidb + pgvector)
│   ├── app/ (config.py, embedding.py, llm.py, main.py, repository.py, service.py)
│   ├── tests/test_ai_service.py
│   ├── Dockerfile
│   └── requirements.txt
├── frontend/                                # React 19 + Vite 6 + Nginx Arayüzü (Port: 5173)
│   ├── src/
│   │   ├── api/client.js
│   │   ├── components/ (AiAssistantTab, BooksTab, BorrowingsTab, DashboardTab, LoginModal, MembersTab, NotificationsTab, ReservationsTab)
│   │   ├── styles/app.css
│   │   ├── App.jsx
│   │   └── main.jsx
│   ├── Dockerfile
│   ├── nginx.conf
│   ├── package.json
│   └── vite.config.js
├── .env.example                             # Gizli anahtar ve ortam değişkeni şablonu
├── docker-compose.yml                       # Üretim odaklı orkestrasyon (yalnızca dış kapılar açık)
├── docker-compose.dev.yml                   # Yerel geliştirme için iç portları 127.0.0.1'e açar
├── pom.xml                                  # 6 Java modülünü derleyen/test eden kök Aggregator POM
└── README.md
```

---

## 🚀 8. Kurulum ve Çalıştırma Rehberi

### Ön Gereksinimler
* **Java 21 (JDK 21)** (`java -version`). Maven Wrapper (`mvnw` / `mvnw.cmd`) projede mevcuttur.
* **Docker Desktop** *(Docker Compose ile çalıştırma için)*.
* **Node.js 22** *(yalnızca frontend'i Docker dışında yerelde çalıştırmak veya derlemek için)*.
* **Python 3.11+** *(yalnızca `ai-service`'i Docker dışında yerelde çalıştırmak veya `pytest` koşmak için)*.

### 1. Ortam Değişkenlerini (`.env`) Hazırlayın
İlk çalıştırmadan önce `.env.example` dosyasını `.env` adıyla kopyalayıp tüm `degistir-...` alanlarını kendi değerlerinizle doldurun (`JWT_SECRET` en az 32 karakter olmalıdır):

```powershell
Copy-Item .env.example .env
```

### 🐳 Seçenek A: Docker Compose ile Çalıştırma (Önerilen)

Backend `Dockerfile`'ları derlenmiş `target/*.jar` dosyalarını kopyaladığı için önce JAR paketlerini üretin, ardından sistemi ayağa kaldırın:

```powershell
.\mvnw.cmd clean package
docker compose up --build
```

> **Geliştirme Modu (İç Servis Portlarıyla Birlikte):** Eureka (`8761`), RabbitMQ yönetimi (`15672`), Swagger UI (`8081–8085`), PostgreSQL (`5432`), Redis (`6379`) ve RabbitMQ AMQP (`5672`) portlarına yalnızca `127.0.0.1` üzerinden erişmek için:
> ```powershell
> docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build
> ```
> *(Kapatmak için `Ctrl + C` veya `docker compose down`.)*

### ⚙️ Seçenek B: Yerelde Elle Çalıştırma Sırası
Yerel ortamda PostgreSQL 16 + `pgvector` (içinde `bookdb`, `memberdb`, `borrowingdb`, `notificationdb`, `aidb` oluşturulmuş), Redis 7 ve RabbitMQ 4 çalışıyor olmalı, kök dizinde `.env` bulunmalıdır.

1. **`discovery-server` (`8761`):**
   ```powershell
   cd discovery-server
   .\mvnw.cmd spring-boot:run
   ```
2. **`book-service` (`8081`), `member-service` (`8083`), `notification-service` (`8084`):** *(ayrı terminallerde)*
   ```powershell
   .\mvnw.cmd -pl book-service spring-boot:run
   .\mvnw.cmd -pl member-service spring-boot:run
   .\mvnw.cmd -pl notification-service spring-boot:run
   ```
3. **`borrowing-service` (`8082`):**
   ```powershell
   .\mvnw.cmd -pl borrowing-service spring-boot:run
   ```
4. **`api-gateway` (`8080`):**
   ```powershell
   .\mvnw.cmd -pl api-gateway spring-boot:run
   ```
5. ***(Opsiyonel)* `frontend` (`5173`):**
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```

> Tüm servisler açıldığında `http://localhost:8761` Eureka panelinde **`API-GATEWAY`**, **`BOOK-SERVICE`**, **`BORROWING-SERVICE`**, **`MEMBER-SERVICE`** ve **`NOTIFICATION-SERVICE`** kayıtlarının **`UP`** göründüğünü doğrulayın.

### 🧪 Test ve Derleme Doğrulaması
* Tüm 6 Java modülünün testlerini çalıştırma (`.env` gerektirmez; test profilleri H2 PostgreSQL modu ve bellek-içi cache kullanır):
  ```powershell
  .\mvnw.cmd test
  ```
* `ai-service` (Python FastAPI) birim/API testlerini çalıştırma:
  ```powershell
  pytest ai-service/tests/test_ai_service.py
  ```
* Frontend üretim derlemesini doğrulama:
  ```powershell
  cd frontend
  npm run build
  ```

---

## 📡 9. API Dokümantasyonu ve Örnek İstekler (cURL)

Tüm dış istekler **API Gateway (`http://localhost:8080`)** üzerinden yapılır.

### 🔐 Kimlik Doğrulama ve Roller (`api-gateway`)

`GET /api/books/**` dışındaki tüm `/api/**` uç noktaları `Authorization: Bearer <TOKEN>` başlığı gerektirir. Demo kullanıcı şifreleri `.env` dosyasındaki `DEMO_*_PASSWORD` değişkenlerinden alınır:

| Kullanıcı | Şifre Kaynağı (`.env`) | Rol | `memberId` | Yetki Kapsamı |
| :--- | :--- | :--- | :---: | :--- |
| `admin` | `DEMO_ADMIN_PASSWORD` | `ADMIN` | `-` | Tüm kitap, üye, ödünç, ceza ödeme, rezervasyon ve bildirim işlemleri |
| `librarian` | `DEMO_LIBRARIAN_PASSWORD` | `LIBRARIAN` | `-` | Tüm kitap, üye, ödünç, ceza ödeme, rezervasyon ve bildirim işlemleri |
| `member1` | `DEMO_MEMBER1_PASSWORD` | `MEMBER` | `1` | Katalog okuma, kendi profili, kendi `memberId=1` ödünç/rezervasyon/bildirim işlemleri |
| `member2` | `DEMO_MEMBER2_PASSWORD` | `MEMBER` | `2` | Katalog okuma, kendi profili, kendi `memberId=2` ödünç/rezervasyon/bildirim işlemleri |

#### 1. Giriş Yap ve Token Al (`POST /api/auth/login`)
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"<DEMO_ADMIN_PASSWORD>"}'
```

#### 2. Yeni Üye Kaydı (`POST /api/auth/register`) & Token Yenileme (`POST /api/auth/refresh`)
```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"yeniuye","password":"Sifre123!","name":"Zeynep Kaya","email":"zeynep@example.com","phone":"05550001122"}'

curl -X POST http://localhost:8080/api/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"<REFRESH_TOKEN>"}'
```

#### 3. Aktif Oturum Bilgisini Al (`GET /api/auth/me`)
```bash
curl -X GET http://localhost:8080/api/auth/me \
  -H "Authorization: Bearer <TOKEN>"
```

---

### 📘 Kitap İşlemleri (`book-service`)

#### 1. Yeni Kitap Ekle (`ADMIN` veya `LIBRARIAN`)
```bash
curl -X POST http://localhost:8080/api/books \
  -H "Authorization: Bearer <ADMIN_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "title": "Suç ve Ceza",
    "author": "Fyodor Dostoyevski",
    "isbn": "978-975-07-1938-7",
    "category": "Roman",
    "publishYear": 1866,
    "stock": 3,
    "totalCopies": 3
  }'
```
*(Yanıt: `201 Created`, `Location: http://localhost:8080/api/books/1`)*

#### 2. Kitapları Listele, Ara ve Sayfala *(Herkese Açık)*
```bash
curl -X GET "http://localhost:8080/api/books?title=suç&page=0&size=10"
```
*(Yanıt başlıklarında `X-Total-Count` ve `X-Total-Pages` döner; isteğe bağlı `author` ve `category` filtreleri de desteklenir.)*

#### 3. ID'ye Göre Kitap Getir, Kategoriler ve Envanter Özeti *(Herkese Açık)*
```bash
curl -X GET http://localhost:8080/api/books/1
curl -X GET http://localhost:8080/api/books/categories
curl -X GET http://localhost:8080/api/books/summary
```

#### 4. Kitap Güncelle (`ADMIN` veya `LIBRARIAN`)
```bash
curl -X PUT http://localhost:8080/api/books/1 \
  -H "Authorization: Bearer <ADMIN_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "title": "Suç ve Ceza (Ciltli)",
    "author": "Fyodor Dostoyevski",
    "isbn": "978-975-07-1938-7",
    "category": "Klasik Roman",
    "publishYear": 1866,
    "stock": 5,
    "totalCopies": 5
  }'
```

#### 5. Kitap Sil (`ADMIN` veya `LIBRARIAN`)
```bash
curl -X DELETE http://localhost:8080/api/books/1 \
  -H "Authorization: Bearer <ADMIN_TOKEN>"
```
*(Ödünçte kopyası yoksa `204 No Content`, varsa `409 Conflict` döner.)*

---

### 👤 Üye İşlemleri (`member-service`)

#### 1. Yeni Üye Ekle (`ADMIN` veya `LIBRARIAN`)
```bash
curl -X POST http://localhost:8080/api/members \
  -H "Authorization: Bearer <ADMIN_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Ahmet Yılmaz",
    "email": "ahmet@example.com",
    "phone": "05551112233"
  }'
```

#### 2. Diğer Üye Uç Noktaları
```bash
# Tüm üyeleri listele (ADMIN / LIBRARIAN)
curl -X GET http://localhost:8080/api/members \
  -H "Authorization: Bearer <ADMIN_TOKEN>"

# ID'ye göre üye getir (MEMBER yalnızca kendi ID'sini görebilir)
curl -X GET http://localhost:8080/api/members/1 \
  -H "Authorization: Bearer <TOKEN>"

# Üye bilgilerini güncelle (ADMIN / LIBRARIAN)
curl -X PUT http://localhost:8080/api/members/1 \
  -H "Authorization: Bearer <ADMIN_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Ahmet Yılmaz","email":"ahmet@example.com","phone":"05559998877","status":"ACTIVE"}'

# Üye durumunu değiştir: ACTIVE veya SUSPENDED (ADMIN / LIBRARIAN)
curl -X PUT "http://localhost:8080/api/members/1/status?status=SUSPENDED" \
  -H "Authorization: Bearer <ADMIN_TOKEN>"

# Üyeyi sil (ADMIN / LIBRARIAN — aktif ödüncü veya ödenmemiş cezası varsa 409 Conflict)
curl -X DELETE http://localhost:8080/api/members/1 \
  -H "Authorization: Bearer <ADMIN_TOKEN>"
```

---

### 📙 Ödünç Alma ve İade İşlemleri (`borrowing-service`)

#### 1. Kitap Ödünç Al (`POST /api/borrowings`)
* `bookId` *(zorunlu)*, `memberId` *(önerilen)*, `borrowerName` *(`memberId` yoksa zorunlu)*, `durationDays` *(1–60 arası, yalnızca `ADMIN`/`LIBRARIAN`)*
```bash
curl -X POST "http://localhost:8080/api/borrowings?bookId=1&memberId=1" \
  -H "Authorization: Bearer <TOKEN>"
```

#### 2. Ödünç Süresini Uzat (`PUT /api/borrowings/{id}/renew`)
```bash
curl -X PUT http://localhost:8080/api/borrowings/1/renew \
  -H "Authorization: Bearer <TOKEN>"
```

#### 3. Kitap İade Et (`PUT /api/borrowings/{id}/return`)
```bash
curl -X PUT http://localhost:8080/api/borrowings/1/return \
  -H "Authorization: Bearer <TOKEN>"
```
* **Örnek Yanıt (`200 OK`):**
```json
{
  "id": 1,
  "bookId": 1,
  "bookTitle": "Suç ve Ceza",
  "memberId": 1,
  "borrowerName": "Ahmet Yılmaz",
  "borrowDate": "2026-11-18",
  "dueDate": "2026-12-02",
  "returnDate": "2026-12-04",
  "renewCount": 0,
  "lateFee": 10.0,
  "lateFeePaid": false,
  "status": "RETURNED"
}
```

#### 4. Gecikme Cezasını Ödendi İşaretle (`PUT /api/borrowings/{id}/pay-fee` — Yalnızca `ADMIN` / `LIBRARIAN`)
```bash
curl -X PUT http://localhost:8080/api/borrowings/1/pay-fee \
  -H "Authorization: Bearer <ADMIN_TOKEN>"
```

#### 5. Ödünç Kayıtlarını Listele / Tekil Getir
```bash
# Opsiyonel filtreler: ?status=BORROWED|OVERDUE|RETURNED&memberId=1
curl -X GET "http://localhost:8080/api/borrowings?status=OVERDUE&memberId=1" \
  -H "Authorization: Bearer <TOKEN>"

curl -X GET http://localhost:8080/api/borrowings/1 \
  -H "Authorization: Bearer <TOKEN>"
```

---

### 📌 Rezervasyon İşlemleri (`borrowing-service`)

```bash
# 1. Stoğu tükenen kitap için rezervasyon sırasına gir (201 Created)
curl -X POST "http://localhost:8080/api/reservations?bookId=1&memberId=1" \
  -H "Authorization: Bearer <TOKEN>"

# 2. Rezervasyonları listele (?status=WAITING|NOTIFIED|FULFILLED|CANCELLED|EXPIRED&memberId=1&bookId=1)
curl -X GET "http://localhost:8080/api/reservations?memberId=1" \
  -H "Authorization: Bearer <TOKEN>"

# 3. Rezervasyonu iptal et
curl -X PUT http://localhost:8080/api/reservations/1/cancel \
  -H "Authorization: Bearer <TOKEN>"
```

---

### 🔔 Bildirim İşlemleri (`notification-service`)

```bash
# 1. Bildirimleri listele (?memberId=1&unreadOnly=true)
curl -X GET "http://localhost:8080/api/notifications?memberId=1&unreadOnly=true" \
  -H "Authorization: Bearer <TOKEN>"

# 2. Bildirimi okundu işaretle
curl -X PUT http://localhost:8080/api/notifications/1/read \
  -H "Authorization: Bearer <TOKEN>"
```

---

### 🤖 AI Kütüphane Asistanı — RAG (`ai-service`)

```bash
# 1. Doğal dille kitap sor (Herkese açık — embedding + pgvector + canlı stok + Gemini)
curl -X POST http://localhost:8080/api/ai/ask \
  -H "Content-Type: application/json" \
  -d '{"question":"İnsanları sürekli izleyen baskıcı bir devlet anlatan kitap var mı?","topK":3}'

# 2. İndeks ve model durumunu gör (Herkese açık)
curl -X GET http://localhost:8080/api/ai/status

# 3. Kitap kataloğunu pgvector indeksine senkronize et (ADMIN / LIBRARIAN)
curl -X POST http://localhost:8080/api/ai/sync \
  -H "Authorization: Bearer <ADMIN_TOKEN>"
```

---

## 🖥️ 10. İzleme, Yönetim ve Dokümantasyon Panelleri

| Panel / Araç | URL | Ek Bilgiler |
| :--- | :--- | :--- |
| **Frontend (React UI)** | `http://localhost:5173` | Katalog, ödünç, rezervasyon, üye, bildirim, **AI Asistan** ve canlı `X-Correlation-Id` izleyici. |
| **Eureka Dashboard** | `http://localhost:8761` | Kayıtlı Java mikroservislerini ve `UP` durumlarını gösterir *(Docker'da `docker-compose.dev.yml` ile `127.0.0.1`'de açılır)*. |
| **RabbitMQ Management** | `http://localhost:15672` | Exchange, kuyruk (`kutuphane.notification.queue`) ve DLQ (`kutuphane.notification.dlq`) izleme *(Docker'da `docker-compose.dev.yml` ile açılır)*. |
| **API Gateway Actuator** | `http://localhost:8080/actuator/health`<br>`http://localhost:8080/actuator/gateway/routes` | Gateway sağlık durumu ve aktif yönlendirme kuralları. |
| **Servis Sağlık Uçları** | `http://localhost:8081/actuator/health` (`book`)<br>`http://localhost:8082/actuator/health` (`borrowing`)<br>`http://localhost:8083/actuator/health` (`member`)<br>`http://localhost:8084/actuator/health` (`notification`)<br>`http://localhost:8085/health` (`ai-service`) | PostgreSQL / Redis / RabbitMQ bağlantı sağlık detayları *(Docker'da `docker-compose.dev.yml` ile `127.0.0.1`'de açılır)*. |
| **Swagger / OpenAPI UI** | `http://localhost:8081/swagger-ui.html` (`book`)<br>`http://localhost:8082/swagger-ui.html` (`borrowing`)<br>`http://localhost:8083/swagger-ui.html` (`member`)<br>`http://localhost:8084/swagger-ui.html` (`notification`)<br>`http://localhost:8085/docs` (`ai-service`) | Her servisin interaktif OpenAPI dokümantasyonu *(Docker'da `docker-compose.dev.yml` ile `127.0.0.1`'de açılır)*. |

---

## ⚠️ 11. Hata Yönetimi ve HTTP Durum Kodları

`book-service`, `borrowing-service`, `member-service` ve `notification-service` üzerinde `@RestControllerAdvice` tabanlı merkezi hata yakalayıcı (`GlobalExceptionHandler`) bulunur. Tüm hatalar (Gateway ve `GatewaySecretFilter` dahil) standart JSON yapısıyla ve `correlationId` bilgisiyle döndürülür:

```json
{
  "status": 409,
  "error": "Conflict",
  "message": "'Suç ve Ceza' adlı kitabın stoğu tükenmiş!",
  "timestamp": "2026-12-08T10:30:12.345678",
  "correlationId": "a7c9f21e-4b3a-4c6f-9e12-8b9a1c3d5e7f"
}
```

| HTTP Kodu | Durum | Fırlatıldığı Senaryolar |
| :---: | :--- | :--- |
| **`400`** | `Bad Request` | Eksik/geçersiz parametre veya istek gövdesi (`MethodArgumentNotValidException`, `ConstraintViolationException`, `MissingServletRequestParameterException`, `IllegalArgumentException`). |
| **`401`** | `Unauthorized` | Token eksik, imzası geçersiz, süresi dolmuş veya giriş bilgileri hatalı (`InvalidTokenException`, `AuthController`). |
| **`403`** | `Forbidden` | Rol/IDOR yetkisi yetersiz (`BorrowingAccessDeniedException`, `NotificationAccessDeniedException`, `JwtAuthGatewayFilter`), doğrudan iç servise `X-Gateway-Secret` olmadan erişim (`GatewaySecretFilter`) veya `/internal/**` uçlarına `X-Internal-Secret` olmadan erişim (`InternalAccessDeniedException`). |
| **`404`** | `Not Found` | İstenen kayıt veritabanında bulunamadığında (`BookNotFoundException`, `MemberNotFoundException`, `BorrowingNotFoundException`, `ReservationNotFoundException`, `NotificationNotFoundException`). |
| **`409`** | `Conflict` | Stok tükenmesi (`OutOfStockException`), çift iade (`BookAlreadyReturnedException`), aynı ISBN/e-posta (`DuplicateIsbnException`, `DuplicateEmailException`), ödünçte kitap/aktif ödünçlü veya borçlu üye silme (`BookInUseException`, `MemberInUseException`), ödünç/ceza/rezervasyon iş kuralı ihlali (`BorrowingRuleViolationException`) veya eşzamanlı güncelleme çakışması (`ObjectOptimisticLockingFailureException`). |
| **`429`** | `Too Many Requests` | `RateLimitWebFilter` (Redis Lua / bellek fallback) tarafından dakika başına giriş (`10/dk`) veya API (`120/dk`) hız sınırı aşıldığında (`Retry-After` başlığıyla). |
| **`500`** | `Internal Server Error` | Ödünç/iade kaydı yazılamayıp Saga telafi adımı çalıştırıldığında (`BorrowingFailedException`) veya beklenmeyen sunucu hatalarında. |
| **`503`** | `Service Unavailable` | `book-service`, `member-service` veya `borrowing-service` kapalı, yavaş veya **Circuit Breaker** açık olduğunda (`BookServiceUnavailableException`, `MemberServiceUnavailableException`, `BorrowingServiceUnavailableException`). |
