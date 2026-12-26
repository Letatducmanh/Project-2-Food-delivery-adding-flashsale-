# Cấu hình, Compose, dependency và migration của 015

Căn cứ: [research.md](../research.md) D226, D229, D232, D237 đến D242. Giá trị sai làm service không khởi động.

## 1. order-service

| Khóa | Biến môi trường | Mặc định | Ràng buộc |
|---|---|---|---|
| `app.flashsale-order.consumer.dependency-retry-interval` | `ORDER_FS_RETRY_INTERVAL` | `3s` | > 0 |
| `app.flashsale-order.consumer.concurrency` | | `3` | ≥ 1 |
| `app.flashsale-order.consumer.max-poll-records` | | `20` | ≥ 1 |
| `app.flashsale-order.write.lock-timeout` | | `3s` | > 0 |
| `app.flashsale-order.write.statement-timeout` | | `5s` | > 0 |
| `app.flashsale-order.write.idle-timeout` (I) | | `5s` | > 0 |
| `app.flashsale-order.write.max-duration` (W) | | `10s` | > 0; W + I ≤ 15 giây |
| `app.flashsale-order.lookup-max-ids` | | `50` | 1 đến 100 |

Lỗi khác dùng lại `app.consumer.retry` (`1s`, `3`). Các khóa đang có không đổi giá trị.

## 2. flashsale-service

| Khóa | Biến môi trường | Mặc định | Ràng buộc |
|---|---|---|---|
| `app.consumer.retry.interval` | | `1s` | ≥ 0 |
| `app.consumer.retry.max-attempts` | | `3` | ≥ 1 |
| `app.flashsale.order-events.dependency-retry-interval` | `FLASHSALE_ORDER_EVENTS_RETRY_INTERVAL` | `3s`, dùng chung khi Redis hoặc cơ sở dữ liệu không dùng được | > 0 |
| `app.flashsale.sweep.enabled` | | `true` | |
| `app.flashsale.sweep.interval` | `FLASHSALE_SWEEP_INTERVAL` | `10s` | > 0 |
| `app.flashsale.sweep.grace` | `FLASHSALE_SWEEP_GRACE` | `30s` | ≥ 20 giây |
| `app.flashsale.sweep.batch-size` | | `50` | 1 đến 50, theo giới hạn của đường nội bộ |
| `app.flashsale.reconcile.enabled` (P3) | | `true` | |
| `app.flashsale.reconcile.interval` (P3) | | `30s` | > 0 |
| `app.flashsale.reconcile.buffer` (P3) | `FLASHSALE_RECONCILE_BUFFER` | `2m` | ≥ ân hạn + nhịp job dự phòng + 30 giây |
| `app.flashsale.reconcile.batch-size` (P3) | | `10` | ≥ 1 |
| `spring.task.scheduling.pool.size` | | `5` (trước là 2) | |

Thêm khối `spring.kafka.consumer` (`group-id: flashsale-service`, `auto-offset-reset: earliest`, hai bộ giải mã chuỗi), `spring.kafka.listener` (`ack-mode: record`, `concurrency: 3`), và client Feign `order-service` (nối 1000 ms, đọc 2000 ms). Không khai `resilience4j.circuitbreaker.instances`: client mới dùng cấu hình `default` đang có.

## 3. Profile test

flashsale-service: `spring.kafka.listener.auto-startup: false`, `app.flashsale.sweep.enabled: false`, `app.flashsale.reconcile.enabled: false`. order-service đã có dòng đầu.

## 4. Docker Compose, Dockerfile, pom

- Compose: thêm các biến môi trường ở mục 1 và 2 cho hai service, kèm mặc định. Không thêm cổng, không thêm service, không thêm phụ thuộc khởi động giữa order-service và flashsale-service.
- `flashsale-service/Dockerfile`: chép `event-consumer-common/src`, build bằng `-am`.
- `flashsale-service/pom.xml`: thêm module `event-consumer-common`. Không thêm thư viện hay phiên bản mới.

## 5. Migration

- `database/flashsale-service/V2__session_reconciled_at.sql`: nguyên văn ở D238, **chỉ tạo ở P3 sau khi được duyệt**.
- order-service: không có.
