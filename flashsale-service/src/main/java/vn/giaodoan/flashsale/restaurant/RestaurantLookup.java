package vn.giaodoan.flashsale.restaurant;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.concurrent.TimeoutException;

import feign.FeignException;
import feign.RetryableException;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Tra món và quán ở restaurant-service, đổi mọi lỗi của lời gọi (research.md D193; sao từ order-service):
 * <ul>
 * <li>mạch mở ({@link CallNotPermittedException}), bulkhead đầy ({@link BulkheadFullException}), 5xx
 * ({@link FeignException.FeignServerException}), lỗi nối hoặc hết giờ đọc ({@link RetryableException}), hết giờ của
 * TimeLimiter ({@link TimeoutException}) → {@link RestaurantUnavailableException};</li>
 * <li>4xx ({@link FeignException.FeignClientException}) → {@code 500 INTERNAL_ERROR}: lỗi hợp đồng giữa hai service,
 * Circuit Breaker bỏ qua ({@code ignoreExceptions}).</li>
 * </ul>
 * Một mạch dùng chung cho cả đường đăng ký và bộ nạp. Spring Cloud OpenFeign bọc lỗi trong ngoại lệ "không có fallback", nên
 * lớp này tìm nguyên nhân trong cả chuỗi. Log chỉ ghi tên lớp ngoại lệ và mã HTTP, KHÔNG ghi thông điệp: thông điệp của
 * {@link FeignException} chứa thân phản hồi.
 */
@Component
public class RestaurantLookup {

    static final String UNAVAILABLE_MESSAGE = "Chưa kiểm tra được thông tin quán, vui lòng thử lại";

    private static final Logger log = LoggerFactory.getLogger(RestaurantLookup.class);

    private final RestaurantLookupClient client;

    RestaurantLookup(RestaurantLookupClient client) {
        this.client = client;
    }

    /**
     * Món có mã trong {@code dishIds} (trùng được gộp, tối đa 31 mã) và quán của chúng. Ném
     * {@link RestaurantUnavailableException} khi restaurant-service không dùng được, {@link ApiException} 500 khi lỗi hợp đồng.
     */
    public OrderLookupResult lookup(Collection<Long> dishIds) {
        try {
            return client.lookup(new LinkedHashSet<>(dishIds));
        } catch (RuntimeException ex) {
            throw translate(ex);
        }
    }

    private static RuntimeException translate(RuntimeException ex) {
        Throwable cause = ex;
        for (int depth = 0; cause != null && depth < 20; depth++) {
            if (cause instanceof FeignException.FeignClientException clientError) {
                log.error("order-lookup trả {} ({}): lỗi hợp đồng giữa flashsale-service và restaurant-service",
                        clientError.status(), clientError.getClass().getSimpleName());
                return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                        "Đã xảy ra lỗi, vui lòng thử lại sau");
            }
            if (cause instanceof CallNotPermittedException || cause instanceof BulkheadFullException
                    || cause instanceof FeignException.FeignServerException || cause instanceof RetryableException
                    || cause instanceof TimeoutException) {
                log.warn("order-lookup không dùng được ({}{})", cause.getClass().getSimpleName(),
                        cause instanceof FeignException feign && feign.status() > 0 ? ", HTTP " + feign.status() : "");
                return new RestaurantUnavailableException(UNAVAILABLE_MESSAGE);
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        // Lỗi khác của lời gọi (ví dụ không giải mã được phản hồi): vẫn là restaurant-service không dùng được
        log.warn("order-lookup lỗi không dự kiến ({})", ex.getClass().getSimpleName());
        return new RestaurantUnavailableException(UNAVAILABLE_MESSAGE);
    }
}
