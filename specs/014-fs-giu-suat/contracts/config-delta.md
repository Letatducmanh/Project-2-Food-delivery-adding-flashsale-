# Cấu hình, Compose và dependency của 014

Căn cứ: [research.md](../research.md) D215, D218, D219, D220. Mọi giá trị có thể đổi bằng biến môi trường; giá trị sai làm service **không khởi động** (kiểm bằng `FlashSalePropertiesTest` và `OutboxPropertiesTest`).

## 1. `application.yml` của flashsale-service

```yaml
app:
  flashsale:
    purchase:
      hold: ${FLASHSALE_RESERVATION_HOLD:5m}            # H: thời hạn giữ chỗ; > 0
      max-concurrent: ${FLASHSALE_PURCHASE_MAX_CONCURRENT:20}   # Bulkhead; ≥ 1; không chờ (max-wait cố định 0)
      readback:
        lock-timeout: ${FLASHSALE_READBACK_LOCK_TIMEOUT:1s}     # chờ hàng rào (D211); > 0
        attempts: 2                                              # số lần đọc lại; ≥ 1
        backoff: 100ms                                           # nghỉ giữa hai lần đọc lại; ≥ 0
  outbox:
    publisher:
      enabled: true
      interval: 1s
      batch-size: 50
      max-retries: 10
      held-log-interval: 60s
spring:
  datasource:
    hikari:
      maximum-pool-size: ${FLASHSALE_DB_POOL_SIZE:30}
      minimum-idle: 5
      connection-timeout: 3000
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}
    producer:
      acks: all
      properties:
        enable.idempotence: true
        max.block.ms: 5000
        request.timeout.ms: 5000
        delivery.timeout.ms: 10000
```

Khối `spring.kafka` và `app.outbox.publisher` **sao nguyên văn** từ `order-service/src/main/resources/application.yml` (kiểm lại bằng diff ở implement). Khóa serializer là `StringSerializer` như order-service.

## 2. `docker-compose.yml`

Khối `flashsale-service`:

- `depends_on`: thêm `kafka: condition: service_healthy` (chỉ thứ tự khởi động; khi chạy, Kafka ngừng không làm service lỗi).
- `environment`: thêm `KAFKA_BOOTSTRAP_SERVERS: kafka:19092`, `FLASHSALE_RESERVATION_HOLD: ${FLASHSALE_RESERVATION_HOLD:-5m}`, `FLASHSALE_PURCHASE_MAX_CONCURRENT: ${FLASHSALE_PURCHASE_MAX_CONCURRENT:-20}`, `FLASHSALE_READBACK_LOCK_TIMEOUT: ${FLASHSALE_READBACK_LOCK_TIMEOUT:-1s}`, `FLASHSALE_DB_POOL_SIZE: ${FLASHSALE_DB_POOL_SIZE:-30}`.
- Vẫn **không** `ports:`; cập nhật chú thích đầu khối (bỏ "013 không phụ thuộc broker").

Khối `api-gateway`: thêm `FLASHSALE_PURCHASE_RATE: ${FLASHSALE_PURCHASE_RATE:-2}` và `FLASHSALE_PURCHASE_BURST: ${FLASHSALE_PURCHASE_BURST:-5}`. Gateway kiểm hai giá trị lúc khởi động: rate ≥ 1 và burst ≥ rate, sai thì không khởi động ([gateway-delta.md](gateway-delta.md) mục 4, D223).

Không biến chứa bí mật mới.

## 3. `pom.xml` của flashsale-service

| Artifact | Phạm vi | Phiên bản | Nguồn |
|---|---|---|---|
| `org.springframework.boot:spring-boot-starter-kafka` | compile | không ghi (BOM Boot 4.1.2) | spring-kafka 4.1.2, kafka-clients 4.2.2 (D130 của 010) |
| `org.testcontainers:testcontainers-kafka` | test | 2.0.5 | như order-service (`apache/kafka:4.3.1`) |

Không thêm `spring-kafka-test`, `kafka-clients` ghim phiên bản, WireMock, Toxiproxy. Chạy `dependency:tree` ở implement, đối chiếu với D130, ghi `docs/phien-ban-cong-nghe.md` mục 14.

## 4. `application-test.yml` (test)

```yaml
spring:
  kafka:
    admin:
      auto-create: false      # KafkaAdmin không tạo topic: ngữ cảnh thường không có Kafka
app:
  outbox:
    publisher:
      enabled: false          # bộ phát chỉ chạy ở test của bộ phát (tự bật lại)
```

Giữ `app.flashsale.lifecycle.enabled: false` như 013. Ngữ cảnh test dùng `spring.datasource.hikari.maximum-pool-size` nhỏ (10) để khỏi vượt `max_connections` của container PostgreSQL test; ngữ cảnh của test đồng thời đặt lớn hơn và đặt `app.flashsale.purchase.max-concurrent` ≥ 500.

## 5. Topic

`flashsale-events`: 3 partition, hệ số sao chép 1, bean `NewTopic` (`TopicBuilder`) trong `KafkaTopicConfig` của flashsale-service. `order-service` (015) khai báo cùng cấu hình khi thêm bên nhận.
