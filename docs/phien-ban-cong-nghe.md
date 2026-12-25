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

## 6. Tính năng 003 (frontend `frontend/`)

Ngày tra cứu: **2026-11-18**. Nguồn: npm registry (`npm view <gói> version`, `peerDependencies`, `engines`), trang cài đặt chính thức của Vite, Tailwind CSS, shadcn/ui, và **một lần cài thử thật trong thư mục tạm** (dựng bằng `create-vite` 9.3.4 mẫu `react-ts`, cài đủ các gói dưới đây, chạy `shadcn init` và `shadcn add`, rồi `npm run build` đạt). Cột "Phiên bản" là bản đã cài thử; khi dựng `frontend/` thật, `package-lock.json` là nguồn chuẩn và bảng này được cập nhật lại bằng `npm ls --depth=0` (**đã cập nhật lần cuối ngày 2026-11-19**, xem mục "Kết quả `npm ls` thật" bên dưới).

Môi trường dev: Node.js **24.19.0**, npm **11.17.0**. Yêu cầu `engines` của các gói: Vite 8 và `@vitejs/plugin-react` 6 cần Node ^20.19 hoặc ≥22.12; `react-router` 8 cần ≥22.22; Vitest 5 cần ^22.12 hoặc ^24; jsdom 31 cần ^24.15. Node 24.19.0 thỏa tất cả.

| Thành phần | Phiên bản | Ghi chú |
|------------|-----------|---------|
| Vite | 8.3.8 | Cổng dev mặc định 5173 (khớp CORS của Gateway); biến môi trường phải có tiền tố `VITE_` |
| `create-vite` (khung dự án) | 9.3.4 | `npm create vite@9.3.4 frontend -- --template react-ts` |
| React, React DOM | 19.3.1 | |
| TypeScript | 7.0.2 (mẫu ghim `~7.0.2`) | Bản mới (trình biên dịch gốc); build `tsc -b` đạt khi cấu hình `paths` mà không có `baseUrl` |
| `@vitejs/plugin-react` | 6.3.0 | peer `vite ^8` |
| Tailwind CSS, `@tailwindcss/vite` | 4.3.5 | Cài bằng plugin Vite, `@import "tailwindcss";` trong CSS, **không có** `tailwind.config.js` |
| shadcn CLI (`shadcn`) | 4.23.0 | `npx shadcn@4.23.0 init -b radix -p nova -y --no-monorepo`; kiểu `radix-nova`; thành phần chép vào `src/components/ui/`. Cần cấu hình bí danh `@/*` trước khi `init` |
| `radix-ui` | 1.8.1 | gói gộp mà thành phần shadcn kiểu radix dùng |
| `class-variance-authority` | 0.7.1 | kéo theo `clsx` 2.1.1 (gói con, không khai báo trực tiếp). `tailwind-merge` **không** cài (gói `cn` thay thế) |
| `cn` | 0.5.2 | `src/lib/utils.ts` do shadcn 4.23.0 sinh ra `export { cn } from "cn"`. Gói này thuộc tổ chức `shadcn-ui` (repo `shadcn-ui/cn`, maintainer shadcn) |
| `tw-animate-css` | 1.4.0 | shadcn `init` thêm vào CSS |
| `lucide-react` | 1.74.0 | Biểu tượng |
| `react-router` | 8.5.1 | Gói chính thức là `react-router` (gói `react-router-dom` còn bản 7.18.5, không dùng) |
| `react-hook-form` | 7.92.0 | |
| `@hookform/resolvers` | 7.0.7 | peer `zod ^3.25 \|\| ^4` |
| `zod` | 4.6.7 | |
| `axios` | 1.21.1 | |
| `@tanstack/react-query` | 5.108.0 | |
| `@fontsource/be-vietnam-pro` | 5.3.0 | Font tự lưu trong gói (bảng token đã duyệt làm bản dựng đầu, 2026-11-18); có tập ký tự `vietnamese`, `latin`, `latin-ext`, trọng lượng 400, 500, 600, 700 |
| `oxlint` | 1.94.0 | Công cụ lint do mẫu `create-vite` 9.3.4 chọn sẵn |

Thư viện kiểm thử (**sinh viên đã chọn phương án A ngày 2026-11-18**, xem `specs/003-giao-dien-xac-thuc/research.md` D7): `vitest` 5.1.0, `jsdom` 31.0.1, `@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/user-event` 14.6.12. Giả lập HTTP bằng adapter Axios tự viết; **không dùng MSW**.

Chưa thêm thư viện STOMP (thuộc tính năng thông báo).

Quan sát khi cài thử:

- `shadcn init` đặt gói `shadcn` vào `dependencies` và `npm audit` báo 6 lỗ hổng mức cao/vừa trong các gói công cụ của nó (`picomatch`, `minimatch` qua `ts-morph`, `@dotenvx/dotenvx`). Gói `shadcn` ở đây chỉ cấp tệp CSS (`shadcn/tailwind.css`) lúc build, không vào mã chạy trên trình duyệt. Khi dựng thật: chuyển `shadcn` sang `devDependencies`, chạy `npm audit` và ghi kết quả ở đây; không chạy `npm audit fix --force` (nó đòi hạ Vite xuống 6).
- `shadcn init` với kiểu `nova` cài sẵn font Geist (không có tập ký tự tiếng Việt đầy đủ): phải gỡ khi chọn font khác.

**Kết quả dựng thật `frontend/` (T001–T005, 2026-11-18):** các gói chính khớp bảng trên (kiểm bằng `npm ls --depth=0`). Khác bảng cài thử: `tailwind-merge` **không** được cài (gói `cn` 0.5.2 thay cho `clsx` + `tailwind-merge` trong `src/lib/utils.ts`; `clsx` 2.1.1 còn lại qua `class-variance-authority` 0.7.1). Đã gỡ `@fontsource-variable/geist` sau `shadcn init`.

**Kết quả `npm ls --depth=0` thật của `frontend/` (2026-11-19, Node 24.19.0, npm 11.17.0)** — mọi gói trực tiếp, đúng bản đã cài theo `package-lock.json`:

| Nhóm | Gói và phiên bản |
|------|------------------|
| Chạy trên trình duyệt (`dependencies`) | `react` 19.3.1, `react-dom` 19.3.1, `react-router` 8.5.1, `react-hook-form` 7.92.0, `@hookform/resolvers` 7.0.7, `zod` 4.6.7, `axios` 1.21.1, `@tanstack/react-query` 5.108.0, `radix-ui` 1.8.1, `class-variance-authority` 0.7.1, `cn` 0.5.2, `lucide-react` 1.74.0, `tw-animate-css` 1.4.0, `@fontsource/be-vietnam-pro` 5.3.0, `tailwindcss` 4.3.5, `@tailwindcss/vite` 4.3.5 (hai gói này khai báo ở `dependencies` nhưng chỉ dùng lúc build) |
| Công cụ build và dev (`devDependencies`) | `vite` 8.3.8, `@vitejs/plugin-react` 6.3.0, `typescript` 7.0.2, `oxlint` 1.94.0, `shadcn` 4.23.0, `@types/node` 24.19.2, `@types/react` 19.3.0, `@types/react-dom` 19.3.0 |
| Kiểm thử (`devDependencies`) | `vitest` 5.1.0, `jsdom` 31.0.1, `@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/user-event` 14.6.12 |

**Xác nhận không có `msw`:** `msw` không có trong `package.json`, `npm ls msw` trả rỗng, không có thư mục `node_modules/msw`. Chuỗi `"msw"` xuất hiện hai lần trong `package-lock.json` chỉ là `peerDependencies` tùy chọn (`optional: true`) của `@vitest/mocker`, không được cài. Giả lập HTTP dùng adapter Axios tự viết (`src/test/mockAdapter.ts`).

**`npm audit` cuối cùng (2026-11-19, sau khi `shadcn` ở `devDependencies`, P5):** `cn` 0.5.2 ở `dependencies` (đã chấp nhận). `npm audit` toàn bộ: **4 lỗ hổng mức vừa, 0 mức cao**, chuỗi duy nhất `minimatch` (DoS khuếch đại `globparts`, GHSA-g3hv-75wg-m249) → `@ts-morph/common` → `ts-morph` → `shadcn`; toàn bộ là công cụ dev, không vào `dist/`. `npm audit --omit=dev` (phần đi vào bản chạy): **0 lỗ hổng**. Cách sửa duy nhất `npm audit` đề nghị là `npm audit fix --force` (cài `shadcn@1.0.0`, thay đổi phá vỡ): **không áp dụng**; theo dõi bản `shadcn` hoặc `ts-morph` mới. Lịch sử: ở T005 (2026-11-18) `npm audit` báo 14 lỗ hổng (12 cao, 2 vừa) gốc từ `picomatch`; nay `picomatch` và các gói kéo theo (`fdir`, `tinyglobby`, `vite`, `vitest`, `@vitejs/plugin-react`) không còn bị báo, chỉ còn chuỗi `minimatch` ở trên. `npm run build` vẫn đạt (JS 599,20 kB).

Nguồn: https://vite.dev/guide/, https://tailwindcss.com/docs/installation/using-vite, https://ui.shadcn.com/docs/installation/vite, npm registry.

## 7. Tính năng 004 (restaurant-service)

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

## 8. Tính năng 005 (restaurant-service)

Ngày tra cứu: **2026-12-01**. Lệnh: `.\mvnw -pl restaurant-service dependency:tree` (197 dòng, gồm cả phạm vi `test`).

**Cây phụ thuộc không đổi so với mục 7:** cùng số dòng, mọi phiên bản ghi trong bảng ở mục 7 giữ nguyên, và `pom.xml` của gốc và của `restaurant-service` không khác nhánh `main`. Nền tảng vẫn là Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4. Tính năng 005 không thêm dependency nào.

**Xác nhận: cây không có** Apache Tika, `spring-kafka`, `spring-boot-starter-security`, `spring-boot-starter-data-redis` (và Lettuce), OpenFeign. Vẫn có `spring-security-crypto:7.1.2` kéo theo từ `spring-cloud-context` như đã ghi ở mục 7.

**Quyết định D25 (ảnh món):** tự kiểm dấu hiệu đầu tệp cho JPEG (`FF D8 FF`) và PNG (8 byte `89 50 4E 47 0D 0A 1A 0A`), không thêm thư viện, không dùng `javax.imageio`.

**Quyết định D19 (đã đo):** trên PostgreSQL **16.15** của dự án (locale `en_US.utf8`), `lower()` hạ đúng chữ hoa tiếng Việt có dấu, nên dùng chỉ mục duy nhất `(restaurant_id, lower(name))`; mã chuẩn hóa NFC vì `lower()` không gộp hai dạng Unicode.

## 9. Tính năng 006 (restaurant-service)

Ngày tra cứu: **2026-12-02**. Lệnh: `.\mvnw -pl restaurant-service dependency:tree` (215 dòng, gồm cả phạm vi `test`; chạy lại ở task T149, không dùng đầu ra của T003). Nền tảng không đổi so với mục 1: Java 21, Spring Boot 4.1.2, Spring Framework 7.0.10, Spring Cloud 2025.1.4.

**Thêm đúng một dependency:** `org.springframework.boot:spring-boot-starter-data-redis` (không ghi phiên bản, theo BOM). Các phiên bản ở mục 7 và 8 giữ nguyên; cây dài thêm 18 dòng so với 197 dòng của mục 7 và 8.

| Thành phần | Phiên bản | Phạm vi / ghi chú |
|------------|-----------|-------------------|
| `spring-boot-starter-data-redis` / `spring-boot-data-redis` | 4.1.2 | `compile`; máy khách mặc định là Lettuce |
| Lettuce (`io.lettuce:lettuce-core`) | 7.5.2.RELEASE | `compile`; `disconnectedBehavior=REJECT_COMMANDS` qua bean `LettuceClientOptionsBuilderCustomizer` (D45); thời hạn chờ 500 ms |
| `redis.clients.authentication:redis-authx-core` | 0.1.1-beta2 | `compile`; kéo theo từ Lettuce |
| Spring Data Redis (`spring-data-redis`) | 4.1.2 | `compile`; kéo theo `spring-data-keyvalue` 4.1.2, `spring-oxm` 7.0.10, `spring-context-support` 7.0.10; `spring-messaging` 7.0.10 kéo theo từ starter. Kho lưu trữ kiểu repository tắt (`spring.data.redis.repositories.enabled=false`) |
| Netty (do Lettuce kéo theo: `netty-common`, `-handler`, `-transport`, `-resolver`, `-resolver-dns`, `-buffer`, `-codec-base`, `-codec-dns`, `-transport-native-unix-common`) | 4.2.19.Final | `compile`; `spring-boot-netty` 4.1.2 ở phạm vi `runtime` |
| Testcontainers (`GenericContainer`, image `redis:8`) | 2.0.5 | `test`; không thêm module riêng, không thêm `spring-boot-starter-data-redis-test` (D37) |
| Máy chủ Redis | `redis:8` | Docker Compose (đã có từ 001) |

**Xác nhận: cây phụ thuộc không có** Apache Tika, `spring-kafka`, `spring-boot-starter-security`, OpenFeign, connection pool (`commons-pool2`). Vẫn có `spring-security-crypto:7.1.2` kéo theo từ `spring-cloud-context` như ở mục 7.

**Quyết định D37 (thư viện):** chỉ `spring-boot-starter-data-redis`; loại `spring-boot-starter-data-redis-test` và `com.redis:testcontainers-redis` (bên thứ ba, ngoài BOM). **D46 chọn B (sinh viên duyệt 2026-12-01):** dùng một kết nối dùng chung, không thêm connection pool; hạn chế đã biết khi service khởi động lúc Redis treo ghi ở `docs/tien-do-thiet-ke-csdl.md` mục 16.3.

**Nguồn tra cứu (tài liệu chính thức):** Spring Boot, mục NoSQL (`https://docs.spring.io/spring-boot/reference/data/nosql.html`): starter dùng Lettuce mặc định; Spring Boot 4.1, phụ lục phiên bản (`https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html`): `lettuce-core` 7.5.2.RELEASE; Lettuce, tùy chọn máy khách (`https://redis.github.io/lettuce/advanced-usage/client-options/`): `disconnectedBehavior`; Testcontainers (`https://java.testcontainers.org/features/creating_container/`): `GenericContainer`; siêu dữ liệu cấu hình `spring-configuration-metadata.json` trong `spring-boot-data-redis-4.1.2.jar` (tên thuộc tính `spring.data.redis.timeout`, `connect-timeout`, `repositories.enabled`, `management.health.redis.enabled`). Chi tiết ở `specs/006-khach-xem-quan/research.md` mục 0.1.

## 10. Tính năng 008 (order-service)

Ngày tra cứu: **2026-12-08**. Lệnh: `.\mvnw -pl order-service dependency:tree` (**241 dòng**, gồm cả phạm vi `test`; chạy ở task T064). Nền tảng không đổi so với mục 1: Java 21, Spring Boot 4.1.2, Spring Framework 7.0.10, Spring Cloud 2025.1.4. Đây là service đầu tiên dùng OpenFeign và Circuit Breaker.

| Thành phần | Phiên bản | Phạm vi / ghi chú |
|------------|-----------|-------------------|
| `spring-cloud-starter-openfeign` / `spring-cloud-openfeign-core` | 5.0.4 | `compile`; HTTP client duy nhất của backend (nguyên tắc II); gọi `lb://restaurant-service` |
| Feign (`feign-core`, `feign-slf4j`, `feign-form`, `feign-form-spring`) | 13.6.1 | `compile`; `feign-form-spring` kéo theo `commons-fileupload` 1.6.0 |
| `spring-cloud-starter-circuitbreaker-resilience4j` / `spring-cloud-circuitbreaker-resilience4j` | 5.0.3 | `compile`; `spring.cloud.openfeign.circuitbreaker.enabled=true` |
| Resilience4j (`resilience4j-circuitbreaker`, `-timelimiter`, `-core`, `-spring-boot3`, `-spring6`, `-micrometer`, `-retry`, `-ratelimiter`, `-consumer`, `-annotations`, `-framework-common`) | 2.3.0 | `compile` (`resilience4j-circularbuffer` ở `runtime`); `retry`, `ratelimiter` chỉ kéo theo, không cấu hình |
| `resilience4j-bulkhead` | 2.3.0 | `compile`; **khai báo trực tiếp** vì ở `spring-cloud-circuitbreaker-resilience4j` nó là `optional`; dùng `SemaphoreBulkhead` (D80) |
| Spring Cloud LoadBalancer (`spring-cloud-starter-loadbalancer`, `spring-cloud-loadbalancer`) | 5.0.4 | `compile`; kéo theo từ `spring-cloud-starter-netflix-eureka-client` 5.0.3, không khai báo riêng |
| `spring-cloud-commons` | 5.0.4 | `compile` |
| `spring-boot-starter-data-redis`, Lettuce `lettuce-core` | 4.1.2, 7.5.2.RELEASE | `compile`; như mục 9 (giỏ hàng, bộ đếm mã đơn) |
| Hibernate ORM (`hibernate-core`) | 7.4.13.Final | `compile`; `ddl-auto=validate` |
| Flyway (`flyway-core`, `flyway-database-postgresql`) | 12.4.0 | `compile`; `V1__init_schema.sql` giữ nguyên, thêm `V2` |
| PostgreSQL JDBC | 42.7.14 | `runtime` |
| Jackson 3 (`tools.jackson.core:jackson-databind`) | 3.1.7 | `compile`; Jackson 2 `jackson-databind` 2.21.7 vẫn có, kéo theo từ `eureka-client` như các service trước |
| Testcontainers (`testcontainers`, `-junit-jupiter`, `-postgresql`, `-jdbc`) | 2.0.5 | `test`; Redis dùng `GenericContainer` (`redis:8`) như mục 9; máy chủ giả restaurant-service trong test dùng `com.sun.net.httpserver` của JDK, không thêm WireMock |

**Xác nhận: cây phụ thuộc không có** `spring-kafka` (outbox chỉ ghi bảng, chưa phát; 010 mới thêm), `spring-boot-starter-security`, `spring-webflux` (không có WebClient), `RestTemplate` không dùng trong mã. Có `spring-security-crypto:7.1.2` kéo theo từ `spring-cloud-commons` (qua `spring-cloud-starter-openfeign`), như mục 7.

**restaurant-service:** chạy lại `.\mvnw -pl restaurant-service dependency:tree` cùng ngày: **215 dòng**, bằng mục 9. 008 chỉ thêm đường đọc nội bộ `/internal/order-lookup` (mã), không đổi dependency.

**Giữ Spring Cloud 2025.1.4** dù start.spring.io (2026-12-07) gợi ý 2025.1.5 cho Boot 4.1.2: CLAUDE.md và mục 1 chốt dòng 2025.1.x, các service 001–007 đã kiểm với 2025.1.4; đổi phiên bản giữa chừng là việc riêng, không thuộc 008.

**Nguồn tra cứu:** `specs/008-order-service/research.md` D80: start.spring.io (`/pom.xml?bootVersion=4.1.2&dependencies=cloud-feign,cloud-resilience4j,...`, `/metadata/client`), BOM `spring-cloud-dependencies-2025.1.4.pom`, `spring-cloud-openfeign-dependencies-5.0.4.pom` (Feign 13.6.1), `spring-cloud-circuitbreaker-dependencies-5.0.3.pom` (Resilience4j 2.3.0), POM của `spring-cloud-starter-circuitbreaker-resilience4j` 5.0.3 và `spring-cloud-starter-netflix-eureka-client` 5.0.3; tài liệu Spring Cloud OpenFeign (mục "Feign Spring Cloud CircuitBreaker Support") và Spring Cloud CircuitBreaker (mục "Bulkhead pattern supporting").

## 11. Tính năng 010 (Kafka, payment-service, `event-consumer-common`)

Ngày tra cứu: **2026-12-09** (bước plan). Lệnh: `mvnw dependency:tree` trên một dự án thử trong thư mục tạm, parent `spring-boot-starter-parent:4.1.2` và các dependency do start.spring.io sinh cho `kafka,testcontainers` (kho mã không đổi ở bước này). Nền tảng không đổi so với mục 1: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4. Ở bước implement chạy lại `.\mvnw -pl order-service dependency:tree`, `.\mvnw -pl payment-service dependency:tree`, `.\mvnw -pl event-consumer-common dependency:tree` trên module thật và cập nhật mục này (số dòng, phạm vi).

| Thành phần | Phiên bản | Phạm vi / ghi chú |
|------------|-----------|-------------------|
| `spring-boot-starter-kafka` → `spring-boot-kafka` | 4.1.2 | `compile`; order-service (phát), payment-service (nhận). Tên starter lấy từ start.spring.io (dependency `kafka`) |
| `org.springframework.kafka:spring-kafka` | 4.1.2 | `compile`; cũng là dependency của thư viện `event-consumer-common` |
| `org.apache.kafka:kafka-clients` | 4.2.2 | `compile`; kéo theo `zstd-jni` 1.5.6-10, `lz4-java` (`at.yawk.lz4`) 1.11.2, `snappy-java` 1.1.10.7 ở `runtime` |
| `org.testcontainers:testcontainers-kafka` | 2.0.5 | `test`; lớp `org.testcontainers.kafka.KafkaContainer`, image `apache/kafka:4.3.1` (cùng Compose) |
| `spring-boot-starter-kafka-test` / `spring-kafka-test` | 4.1.2 | **không dùng**: kéo broker nhúng `kafka-server`, `kafka_2.13` 4.2.2, không phải bản 4.3.1 đang chạy |

**Cây phụ thuộc thật (bước implement, T050, 2026-12-09).** Lệnh `.\mvnw.cmd -q -pl <module> dependency:tree -DoutputFile=<tệp>` trên ba module của kho mã. Mọi phiên bản trong bảng trên **khớp** cây thật; không phải sửa dòng nào.

| Module | Số dòng cây | `spring-kafka` | `kafka-clients` | `testcontainers-kafka` | Ghi chú |
|--------|-------------|----------------|-----------------|------------------------|---------|
| `event-consumer-common` | 91 | 4.1.2 `compile` (khai báo trực tiếp, không qua starter) | 4.2.2 `compile` | 2.0.5 `test` | `spring-boot-starter-kafka` 4.1.2 chỉ ở `test` (ngữ cảnh Spring của test) |
| `order-service` | 249 | 4.1.2 `compile` (qua `spring-boot-starter-kafka` → `spring-boot-kafka`) | 4.2.2 `compile` | 2.0.5 `test` | `zstd-jni` 1.5.6-10, `lz4-java` 1.11.2, `snappy-java` 1.1.10.7 ở `runtime`. Ở bước 010 chưa có `event-consumer-common`; từ 011 đã có (mục 12) |
| `payment-service` | 201 | 4.1.2 `compile` (qua `spring-boot-starter-kafka`) | 4.2.2 `compile` | 2.0.5 `test` | `event-consumer-common` 0.0.1-SNAPSHOT `compile`; nén như order-service |

Cả ba cây **không có** `spring-kafka-test`, `kafka-server`, `kafka_2.13`, `spring-boot-starter-security`, `spring-webflux` (tìm bằng `grep -E` trên tệp cây). Testcontainers cùng bản 2.0.5 ở cả ba module (`testcontainers`, `-junit-jupiter`, `-postgresql`, `-kafka`); Mockito 5.23.0 (`test`, qua `spring-boot-starter-test`).

**Tương thích client 4.2.2 với broker 4.3.1 đã kiểm bằng test:** các lớp test của T023–T027 (order-service phát lên `apache/kafka:4.3.1` trong Testcontainers, gồm ca `pause`/`unpause` broker) và T035 (payment-service nhận từ cùng image) đều xanh. Smoke trên Kafka của Compose (T051) chưa chạy ở thời điểm ghi.

**Client 4.2.2 với broker 4.3.1:** Boot 4.1.2 quản lý `kafka-clients` 4.2.2, thấp hơn broker 4.3.1 trong Compose. Tài liệu Kafka 4.3 (`https://kafka.apache.org/43/getting-started/compatibility/`) chỉ có bảng cho broker 4.0 (client 3.x tương thích đầy đủ); KIP-896 nêu Java client 4.x cần broker từ 2.1. Không có câu nào nói riêng về client 4.2 với broker 4.3, nên dự án **không ghim** `kafka-clients` khác BOM, và **kiểm tương thích bằng test tích hợp với broker `apache/kafka:4.3.1` thật** (Testcontainers) cùng smoke trên Kafka của Compose.

**Nguồn tra cứu:** start.spring.io `/metadata/client` (dependency `kafka`, `testcontainers`; Boot mặc định 4.2.0, danh sách bản có 4.1.3 nhưng không còn 4.1.2) và `/pom.xml?bootVersion=4.1.3&dependencies=kafka,testcontainers` (đổi parent về 4.1.2 rồi giải); `spring-configuration-metadata.json` trong `spring-boot-kafka-4.1.2.jar` (`spring.kafka.bootstrap-servers`, `spring.kafka.admin.auto-create` mặc định `true`, `spring.kafka.consumer.auto-offset-reset`, `spring.kafka.listener.ack-mode`…); `javap` trên `kafka-clients-4.2.2.jar` (`TimeoutException` và `NetworkException` thuộc nhánh `RetriableException`, `RecordTooLargeException` thì không) và `spring-kafka-4.1.2.jar` (`DeadLetterPublishingRecoverer`, `DefaultErrorHandler`). Chi tiết ở `specs/010-kafka-thanh-toan-nen/research.md` D130.

## 12. Tính năng 011 (VNPay, hoàn tiền, hủy đơn quá hạn: payment-service, order-service)

Ngày tra cứu: **2026-12-15**. Lệnh: `.\mvnw.cmd -pl payment-service,order-service dependency:tree -B` (không `clean test`), BUILD SUCCESS. Nền tảng không đổi so với mục 1: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4. Số dòng cây (đếm dòng bắt đầu bằng `+-`, `\-` hoặc `|`, không kể dòng gốc): `order-service` 249, `payment-service` 208.

| Module | Thay đổi dependency so với `main` | Phiên bản trong cây thật | Lý do |
|--------|-----------------------------------|--------------------------|-------|
| `payment-service` | thêm `spring-cloud-starter-openfeign` | `spring-cloud-starter-openfeign` / `spring-cloud-openfeign-core` / `spring-cloud-commons` 5.0.4; Feign (`feign-core`, `feign-slf4j`, `feign-form`, `feign-form-spring`) 13.6.1; cả hai khớp bản ở mục 10 | gọi API hoàn tiền và truy vấn giao dịch của VNPay bằng Feign client (`VnpayApiClient`, không thử lại tự động); HTTP client duy nhất của backend (nguyên tắc II). **Không** có Resilience4j trong cây của module này |
| `order-service` | thêm module nội bộ `event-consumer-common` | `vn.giaodoan:event-consumer-common` 0.0.1-SNAPSHOT `compile` (khai báo bằng `${project.version}`); kéo theo `spring-kafka` 4.1.2 và `kafka-clients` 4.2.2, **cùng bản** với `spring-boot-starter-kafka` 4.1.2 đã có từ mục 11 | nhận `payment-events` bằng Idempotent Consumer (`PaymentEventListener`) |

Cấu hình kiểm thử: `payment-service/pom.xml` đặt thuộc tính surefire `app.outbox.publisher.enabled=false`, để job phát outbox không chạy trong test.

**Xác nhận: 011 không thêm phiên bản nào ngoài BOM đã dùng.** Mọi dòng mới trong cây đều nằm trong BOM Spring Cloud 2025.1.4 hoặc Spring Boot 4.1.2, và trùng bản đã ghi ở mục 10 và 11. Cây của `payment-service` có `spring-security-crypto` 7.1.2 kéo theo từ `spring-cloud-commons` (qua `spring-cloud-starter-openfeign`), như đã ghi ở mục 7 và 10. Hai cây không có `spring-webflux` nên không có WebClient; `RestTemplate` không dùng trong mã.

## 13. Tính năng 013 (flashsale-service)

Ngày tra cứu: **2026-12-20**. Lệnh: `.\mvnw.cmd -B -q -pl flashsale-service dependency:tree` (ghi cây ra tệp tạm), BUILD SUCCESS, cây **241 dòng**. Nền tảng không đổi: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4. Nguồn phiên bản là BOM đã chốt ở mục 10–12 (pom của module không ghi phiên bản nào), đúng D189 của `specs/013-fs-phien/research.md`.

| Thành phần | Phiên bản trong cây thật | Phạm vi |
|------------|--------------------------|---------|
| `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway`, `-actuator`, `-data-redis` | 4.1.2 | `compile` |
| `flyway-database-postgresql` | 12.4.0 | `compile` |
| `postgresql` | 42.7.14 | `runtime` |
| `lettuce-core` (qua `starter-data-redis`) | 7.5.2.RELEASE | `compile` |
| `spring-cloud-starter-netflix-eureka-client` / `spring-cloud-netflix-eureka-client` | 5.0.3 | `compile` |
| `spring-cloud-starter-openfeign` / `spring-cloud-openfeign-core` / `spring-cloud-commons` | 5.0.4 | `compile` |
| `feign-core` | 13.6.1 | `compile` |
| `spring-cloud-starter-circuitbreaker-resilience4j` / `spring-cloud-circuitbreaker-resilience4j` | 5.0.3 | `compile` |
| `resilience4j-circuitbreaker`, `resilience4j-timelimiter`, `resilience4j-bulkhead` | 2.3.0 | `compile` (bulkhead khai báo riêng vì optional) |
| `spring-boot-testcontainers` | 4.1.2 | `test` |
| `testcontainers-junit-jupiter`, `testcontainers-postgresql` | 2.0.5 | `test` |

**Xác nhận:** cây **không có** `spring-kafka`, `spring-boot-starter-kafka`, `kafka-clients`, `spring-boot-starter-security`, `spring-webflux`, Redisson, ShedLock, WireMock (tìm bằng `grep -ciE` trên tệp cây, kết quả 0). So với `order-service` đã bỏ `spring-boot-starter-kafka`, `event-consumer-common` và `testcontainers-kafka`. Redis trong test dùng `GenericContainer("redis:8")` (không thêm thư viện). 013 không thêm phiên bản nào ngoài BOM đã dùng.

## 14. Tính năng 014 (flashsale-service: giữ suất, bộ phát outbox)

Ngày tra cứu: **2026-12-25**. Lệnh: `./mvnw -pl flashsale-service dependency:tree`, BUILD SUCCESS. Nền tảng không đổi: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4. Chỉ thêm hai artifact vào `flashsale-service/pom.xml`, đều **không ghi phiên bản** (theo BOM), đúng D220 của `specs/014-fs-giu-suat/research.md` và khớp mục 11 (tính năng 010).

| Thành phần | Phiên bản trong cây thật | Phạm vi |
|------------|--------------------------|---------|
| `spring-boot-starter-kafka` / `spring-boot-kafka` | 4.1.2 | `compile` |
| `spring-kafka` | 4.1.2 | `compile` |
| `kafka-clients` | 4.2.2 | `compile` |
| `testcontainers-kafka` | 2.0.5 | `test` |

**Ghi chú:** Bulkhead của đường mua dùng `resilience4j-bulkhead` 2.3.0 đã có từ 013. Test dùng image `apache/kafka:4.3.1`, cùng bản với Docker Compose. Không thêm `spring-kafka-test`, `spring-boot-starter-kafka-test`, WireMock hay Toxiproxy; `kafka-clients` không ghim phiên bản (`BuildWiringTest` kiểm điều này).
