package vn.giaodoan.flashsale.release;

import java.util.List;
import java.util.UUID;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Lời gọi đọc tới order-service (tính năng 015, research.md D236; contracts/order-internal-api.md). Chỉ để ĐỌC. Thời gian
 * chờ và Circuit Breaker đặt ở {@code application.yml}. Không gọi thẳng: đi qua {@link OrderLookup}.
 */
@FeignClient(name = "order-service")
public interface OrderLookupClient {

    /** {@code reservationIds}: 1 đến 50 mã, gửi dạng lặp tham số. */
    @GetMapping("/internal/flash-sale-orders")
    Reply lookup(@RequestParam("reservationIds") List<UUID> reservationIds);

    record Reply(List<Entry> orders) {
    }

    /** {@code found} là kiểu bao để phân biệt "vắng mặt" với {@code false}. */
    record Entry(UUID reservationId, Boolean found, Long orderId, String status, String cancelReason) {
    }
}
