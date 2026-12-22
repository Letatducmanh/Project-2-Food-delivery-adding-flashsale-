package vn.giaodoan.flashsale.restaurant;

import java.util.Collection;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Lời gọi đọc tới restaurant-service (research.md D193). OpenFeign là HTTP client duy nhất của backend; chỉ dùng để ĐỌC,
 * không đổi trạng thái của service khác. Thời gian chờ, Circuit Breaker, TimeLimiter và bulkhead đặt ở
 * {@code application.yml}. Không gọi thẳng: đi qua {@link RestaurantLookup} để đổi lỗi thành ngoại lệ của service.
 */
@FeignClient(name = "restaurant-service")
public interface RestaurantLookupClient {

    /** {@code dishIds}: 1–31 mã khác nhau, gửi dạng lặp tham số ({@code dishIds=1&dishIds=2}). */
    @GetMapping("/internal/order-lookup")
    OrderLookupResult lookup(@RequestParam("dishIds") Collection<Long> dishIds);
}
