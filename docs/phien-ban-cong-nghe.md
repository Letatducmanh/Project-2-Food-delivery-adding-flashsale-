# Phiên bản công nghệ đã dùng (tính năng 001)

Ngày tra cứu: **2026-11-06**. Đáp ứng FR-013. Các phiên bản thư viện lấy từ cây phụ thuộc thật Maven đã giải (`.\mvnw -pl <module> dependency:tree`), nên đây là phiên bản **thực sự được nạp**, không phải phiên bản dự định. Phiên bản chọn lúc thiết kế có nguồn ở `specs/001-nen-tang-he-thong/research.md` mục 1 (start.spring.io, trang spring.io của từng dự án).

Khi nâng phiên bản: sửa `pom.xml` gốc hoặc thẻ image, chạy lại hai lệnh nêu trên và cập nhật tệp này.

## 1. Nền tảng và khung ứng dụng

| Thành phần | Phiên bản | Nơi khai báo / ghi chú |
|------------|-----------|------------------------|
| Java | 21 (JDK máy dev: Oracle 21.0.12; trong container: Temurin 21.0.12.1) | `java.version` trong `pom.xml` gốc |
| Maven | 3.10.0 (qua Maven Wrapper `mvnw`) | `.mvn/wrapper/maven-wrapper.properties` |
| Spring Boot | 4.1.2 | `spring-boot-starter-parent` trong `pom.xml` gốc |
| Spring Cloud (release train) | 2025.1.4 | `spring-cloud.version` trong `pom.xml` gốc |
| Spring Cloud Gateway (`spring-cloud-gateway-server-webflux`) | 5.0.4 | BOM Spring Cloud; `api-gateway` |
| Spring Cloud Commons | 5.0.4 | BOM Spring Cloud |
| Spring Cloud Netflix Eureka (client và server) | 5.0.3 | BOM Spring Cloud; client ở `api-gateway`, server ở `discovery-server` |
| Eureka (Netflix, `eureka-core-jersey3`) | 2.0.6 | kéo theo bởi starter Eureka server |
| Spring Framework (`spring-webflux`, `spring-webmvc`) | 7.0.10 | `api-gateway` dùng WebFlux; `discovery-server` dùng WebMVC (Eureka server là servlet) |
| Spring Security (core, web, oauth2-resource-server, oauth2-jose) | 7.1.2 | `api-gateway` |
| Nimbus JOSE + JWT | 10.9.1 | kéo theo `spring-security-oauth2-jose`; dùng cả `DefaultJWTClaimsVerifier` |
| Netty (`netty-handler`, `netty-codec-http`, `netty-transport`) | 4.2.19.Final | kéo theo Reactor Netty |
| Reactor Netty (`reactor-netty-http`) | 1.3.8 | `api-gateway` |
| Lettuce (`lettuce-core`) | 7.5.2.RELEASE | máy khách Redis của `api-gateway` |
| Jackson 3 (`tools.jackson.core:jackson-databind`) | 3.1.7 | Spring Boot 4 dùng Jackson 3 làm mặc định |
| Jackson 2 (`com.fasterxml.jackson.core:jackson-databind`) | 2.21.7 | còn trong cây vì Eureka client dùng Jackson 2 |
| Tomcat nhúng (`tomcat-embed-core`) | 11.0.27 | `discovery-server` |
| Jersey | 4.0.3 (server, client), 3.0.5 (`jersey-apache-connector`) | kéo theo Eureka |

## 2. Thư viện kiểm thử

| Thành phần | Phiên bản |
|------------|-----------|
| JUnit Jupiter | 6.0.3 |
| Mockito (`mockito-junit-jupiter`) | 5.23.0 |
| Testcontainers (`testcontainers`, `testcontainers-junit-jupiter`) | 2.0.5 |
| `spring-boot-testcontainers` | 4.1.2 |

Test của `api-gateway` dùng Redis thật qua Testcontainers với image `redis:8` (xem `RedisTestSupport`).

## 3. Image Docker

Thẻ có phiên bản đầy đủ thì tự xác định. Thẻ **nổi** (chỉ ghi chính, ví dụ `postgres:16`) trỏ tới bản khác nhau theo thời điểm kéo, nên bảng ghi thêm **phiên bản thực tế của bản đã kéo về máy** ngày 2026-11-06 và digest của nó (lấy bằng `docker run --rm --entrypoint … <image>` và `docker image inspect`).

| Image (thẻ khai báo) | Nơi dùng | Thẻ nổi? | Phiên bản thực tế đã kéo | Digest | Ngày tạo image |
|----------------------|----------|----------|--------------------------|--------|----------------|
| `postgres:16` | `docker-compose.yml` | Có | PostgreSQL 16.15 (Debian 16.15-1.pgdg13+2) | `sha256:1beaa3084eee2676f20a9cd9928f0bf2c5bf674f8e49f81017912183d377c61c` | 2026-10-28 |
| `redis:8` | `docker-compose.yml`, Testcontainers | Có | Redis server 8.10.3 | `sha256:4764ce37931aac77c0d033680b339b19b4a4a81772204d268947cb851212d0ac` | 2026-10-28 |
| `apache/kafka:4.3.1` | `docker-compose.yml` | Không (cố định) | Kafka 4.3.1 (`kafka-topics.sh --version` trong container trả `4.3.1`; jar `kafka_2.13-4.3.1`, `kafka-clients-4.3.1`) | `sha256:77e3df9054047a88b520d0cc46e16696d3b22022e1d580aeccd2632df6532837` | 2026-06-17 |
| `ghcr.io/kafbat/kafka-ui:v1.5.0` | `docker-compose.yml` | Không (cố định) | Kafka UI v1.5.0 (chạy trên Java 25.0.2 trong image) | `sha256:7cda86a33344160309fdb65146332e4da65db81a945614f2fe32e210803f6fd1` | 2026-04-20 |
| `maven:3-eclipse-temurin-21` | tầng build của `Dockerfile` hai module | Có | Apache Maven 3.10.0; Java 21.0.13 (Eclipse Adoptium) | `sha256:9673eef9ed503146591667ffb92eaaa22f1b8899ed60d9df0df4da3f3a1214a6` | 2026-11-03 |
| `eclipse-temurin:21-jre` | tầng chạy của `Dockerfile` hai module | Có | OpenJDK Temurin 21.0.12.1+1 (LTS) | `sha256:f37956012e0cb88400e5b3689aeae2d2d735364c1922ae2225536163b5a99f56` | 2026-10-26 |

Lưu ý:

- Thẻ nổi kéo lại sau này có thể ra bản vá khác (ví dụ `postgres:16` lên 16.16). Muốn tái lập đúng, ghim bằng digest: `image: postgres@sha256:…`. Tính năng này chưa ghim vì bản vá nhỏ của cùng dòng chính được chấp nhận và thẻ nổi nhận được bản vá bảo mật.
- Image `maven:3-eclipse-temurin-21` tại thời điểm tra có JDK 21.0.13 còn `eclipse-temurin:21-jre` có JRE 21.0.12.1: hai bản vá khác nhau của cùng Java 21 (build bằng JDK mới hơn, chạy trên JRE cũ hơn một bản vá). Không gây lỗi vì cùng dòng 21 và mã nhắm `release 21`.
- Kafka và Kafka UI đã ghim đủ phiên bản. Muốn ghim bằng thẻ phiên bản thay vì digest cho Redis và PostgreSQL, dùng `redis:8.10.3` và `postgres:16.15` (kiểm tra thẻ có tồn tại trên Docker Hub trước khi đổi).

## 4. Nguồn tra cứu

- start.spring.io (`/metadata/client`, và POM do start.spring.io sinh ngày 2026-10-29): Spring Boot 4.1.2, Spring Cloud 2025.1.4.
- https://spring.io/projects/spring-boot và https://spring.io/projects/spring-cloud: phiên bản GA, ma trận tương thích Boot và Cloud.
- Cây phụ thuộc Maven đã giải ngày 2026-11-06 (bảng 1 và 2).
- Docker: `docker image inspect` và chạy lệnh phiên bản trong từng image ngày 2026-11-06 (bảng 3).
- Cây phụ thuộc Maven của `identity-service` và `api-gateway` ngày 2026-11-18 (mục 5).

## 5. Tính năng 002 (identity-service)

Ngày tra cứu: **2026-11-18**. Lấy từ cây phụ thuộc Maven đã giải: `.\mvnw -pl identity-service dependency:tree` và `.\mvnw -pl api-gateway dependency:tree`. Nền tảng (Java, Spring Boot 4.1.2, Spring Cloud 2025.1.4, Spring Framework 7.0.10) giữ nguyên như bảng 1; các dòng dưới đây chỉ là phần `identity-service` dùng thêm hoặc dùng khác `api-gateway`.

| Thành phần | Phiên bản | Phạm vi / ghi chú |
|------------|-----------|-------------------|
| Hibernate ORM (`hibernate-core`) | 7.4.13.Final | `compile`; qua `spring-boot-starter-data-jpa`, `ddl-auto=validate` |
| Spring Data JPA | 4.1.2 | `compile` |
| Hibernate Validator | 9.1.5.Final | `compile`; Jakarta Validation API 3.1.1 |
| Flyway (`flyway-core`, `flyway-database-postgresql`) | 12.4.0 | `compile`; qua `spring-boot-starter-flyway` 4.1.2 (Spring Boot 4 tách Flyway ra starter riêng) |
| PostgreSQL JDBC driver (`org.postgresql:postgresql`) | 42.7.14 | `runtime` |
| Lettuce (`lettuce-core`) | 7.5.2.RELEASE | `compile`; cùng bản với `api-gateway` |
| Spring Data Redis | 4.1.2 | `compile`; dùng `StringRedisTemplate` để ghi `auth:blacklist:{jti}` |
| Spring Security Crypto | 7.1.2 | `compile`; `BCryptPasswordEncoder` (chỉ băm mật khẩu) |
| Spring Security OAuth2 JOSE (`spring-security-oauth2-jose`) | 7.1.2 | `compile`; `NimbusJwtEncoder` ký JWT. Kéo theo `spring-security-core` và `spring-security-oauth2-core` 7.1.2 |
| Nimbus JOSE + JWT | 10.9.1 | `compile`; qua `spring-security-oauth2-jose` |
| Jackson 3 (`tools.jackson.core:jackson-databind`) | 3.1.7 | `compile` |
| Jackson 2 (`com.fasterxml.jackson.core:jackson-databind`) | 2.21.7 | `compile`; còn trong cây vì Eureka client dùng Jackson 2 |
| Spring Cloud Netflix Eureka client | 5.0.3 | `compile`; Spring Cloud Commons 5.0.4 |
| Micrometer | 1.17.2 | `compile`; qua actuator (cổng quản trị 8083) |
| Testcontainers (`testcontainers`, `-junit-jupiter`, `-postgresql`) | 2.0.5 | `test`; PostgreSQL 16 và Redis 8 thật |
| JUnit Jupiter / Mockito / AssertJ | 6.0.3 / 5.23.0 / 3.27.7 | `test` |

**Xác nhận (research.md D1): cây phụ thuộc của `identity-service` không có `spring-boot-starter-security` và không có `spring-security-web`.** Chỉ có `spring-security-crypto`, `spring-security-core`, `spring-security-oauth2-core`, `spring-security-oauth2-jose` 7.1.2. `spring-security-web`, `spring-security-config` và `spring-security-oauth2-resource-server` chỉ có ở `api-gateway`, nơi giải mã JWT. `identity-service` chỉ ký token, không giải mã token và không có bộ lọc bảo mật: kiểm tra token do Gateway làm.

`api-gateway` giữ nguyên bảng 1: Spring Security 7.1.2, Nimbus 10.9.1, Lettuce 7.5.2.RELEASE, Spring Data Redis 4.1.2, Testcontainers 2.0.5 (không đổi so với 2026-11-06).

Image `identity-service`: tầng build `maven:3-eclipse-temurin-21`, tầng chạy `eclipse-temurin:21-jre` (cùng thẻ với `api-gateway` và `discovery-server`; thẻ nổi, xem lưu ý ở mục 3).

## 6. Tính năng 004 (restaurant-service)

Ngày tra cứu: **2026-11-22**. Lấy từ cây phụ thuộc Maven đã giải: `.\mvnw -pl restaurant-service dependency:tree` (197 dòng, gồm cả phạm vi `test`). Nền tảng không đổi so với mục 1: Java 21, Spring Boot 4.1.2, Spring Framework 7.0.10, Spring Cloud 2025.1.4.

| Thành phần | Phiên bản | Phạm vi / ghi chú |
|------------|-----------|-------------------|
| Hibernate ORM (`hibernate-core`) | 7.4.13.Final | `compile`; qua `spring-boot-starter-data-jpa`, `ddl-auto=validate`. Jakarta Persistence API 3.2.0 |
| Spring Data JPA | 4.1.2 | `compile` |
| Hibernate Validator | 9.1.5.Final | `compile`; Jakarta Validation API 3.1.1; qua `spring-boot-starter-validation` |
| Flyway (`flyway-core`, `flyway-database-postgresql`) | 12.4.0 | `compile`; qua `spring-boot-starter-flyway` 4.1.2 |
| PostgreSQL JDBC driver (`org.postgresql:postgresql`) | 42.7.14 | `runtime` |
| Spring Cloud Netflix Eureka client | 5.0.3 | `compile`; Eureka client 2.0.6, Spring Cloud Commons và Context 5.0.4 |
| Micrometer | 1.17.2 | `compile`; qua actuator (cổng quản trị 8085) |
| Tomcat nhúng (`tomcat-embed-core`) | 11.0.27 | `compile`; qua `spring-boot-starter-webmvc` |
| Jackson 3 (`tools.jackson.core:jackson-databind`) | 3.1.7 | `compile`; phần chú thích vẫn ở `com.fasterxml.jackson.annotation` (jackson-annotations 2.21) |
| Jackson 2 (`com.fasterxml.jackson.core:jackson-databind`) | 2.21.7 | `compile`; còn trong cây vì Eureka client dùng Jackson 2 |
| Logback | 1.5.38 | `compile`; test bắt log bằng `ListAppender` của Logback |
| Testcontainers (`testcontainers`, `-junit-jupiter`, `-postgresql`) | 2.0.5 | `test`; PostgreSQL 16 thật (`org.testcontainers.postgresql.PostgreSQLContainer`) |
| JUnit Jupiter (gồm `junit-jupiter-params`) / Mockito / AssertJ | 6.0.3 / 5.23.0 / 3.27.7 | `test` |
| Spring Test | 7.0.10 | `test`; có `@MockitoSpyBean` trong `org.springframework.test.context.bean.override.mockito` |

**Xác nhận: cây phụ thuộc của `restaurant-service` không có** `spring-boot-starter-security`, `spring-security-web`, `spring-security-config`, `spring-security-core`, `spring-boot-starter-data-redis` (và Lettuce), Apache Tika, `spring-kafka` (và `kafka-clients`), OpenFeign (`spring-cloud-starter-openfeign`, `feign-*`). Kiểm bằng cách tìm các chuỗi `security`, `tika`, `kafka`, `redis`, `feign` trong cây. **Một ngoại lệ cần ghi rõ:** có `org.springframework.security:spring-security-crypto:7.1.2` (`compile`), kéo theo từ `spring-cloud-context` của `spring-cloud-starter` (`spring-cloud-starter-netflix-eureka-client` → `spring-cloud-starter` → `spring-cloud-context` → `spring-security-crypto`), không do `pom.xml` của module khai báo. Đây chỉ là thư viện mã hóa (bộ mã hóa mật khẩu và văn bản), không có bộ lọc bảo mật, không có cấu hình xác thực tự động; phân quyền vẫn do `RoleInterceptor` đọc `X-User-Id` và `X-User-Roles` do Gateway gắn. Giữ nguyên, không loại trừ khỏi cây vì `spring-cloud-context` khai báo bắt buộc.

**Quyết định D1 (kiểm loại tệp):** tự kiểm dấu hiệu đầu tệp (PDF `%PDF-`, JPEG `FF D8 FF`, PNG 8 byte `89 50 4E 47 0D 0A 1A 0A`), không thêm thư viện (không Tika). Đuôi tên lưu suy ra chỉ từ loại nội dung đã nhận diện.

**Thuộc tính multipart (đã kiểm chứng ở Spring Boot 4.1.2):** đọc từ `META-INF/spring-configuration-metadata.json` trong `spring-boot-servlet-4.1.2.jar`, lớp `org.springframework.boot.servlet.autoconfigure.MultipartProperties`: `spring.servlet.multipart.max-file-size` (kiểu `DataSize`, mặc định `1MB`), `spring.servlet.multipart.max-request-size` (`DataSize`, mặc định `10MB`), cũng có `enabled`, `file-size-threshold`, `location`, `resolve-lazily`, `strict-servlet-compliance`. Đơn vị `MB` của `DataSize` là 1024 × 1024 byte, nên `21MB` là 21 MiB (22 020 096 byte). Service đặt cả hai ở `21MB`; giới hạn 10 MiB mỗi tệp do mã kiểm (`app.documents.max-file-bytes`).

**Nguồn tra cứu:** MultipartProperties của Spring Boot 4.0.5 và trang Common Application Properties (tài liệu chính thức, đối chiếu tên thuộc tính); siêu dữ liệu cấu hình trong `spring-boot-servlet-4.1.2.jar` (xác nhận ở 4.1.2); cây phụ thuộc Maven của `restaurant-service` ngày 2026-11-22.
