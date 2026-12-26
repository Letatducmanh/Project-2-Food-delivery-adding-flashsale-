package vn.giaodoan.order.flashsale;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;

/**
 * {@code GET /internal/flash-sale-orders} (tính năng 015; FR-112; research.md D236; contracts/order-internal-api.md), cho job
 * dự phòng của flashsale-service. Không cần danh tính; Gateway chặn {@code /api/*}{@code /internal/**}. Từ 1 đến 50 mã; mã
 * lặp được gộp. Tham số nhận dạng chuỗi vì {@code UUID.fromString} chấp nhận cả dạng rút gọn.
 */
@RestController
public class FlashSaleOrderLookupController {

    private static final int MAX_IDS = 50;

    /** Thân phản hồi. */
    public record Lookup(List<FlashSaleOrderLookupReader.Entry> orders) {
    }

    private final FlashSaleOrderLookupReader reader;

    public FlashSaleOrderLookupController(FlashSaleOrderLookupReader reader) {
        this.reader = reader;
    }

    @GetMapping("/internal/flash-sale-orders")
    public Lookup lookup(@RequestParam("reservationIds") List<String> reservationIds) {
        if (reservationIds.isEmpty() || reservationIds.size() > MAX_IDS) {
            throw invalid("Cần từ 1 đến " + MAX_IDS + " mã giữ chỗ");
        }
        Set<UUID> ids = new LinkedHashSet<>();
        for (String value : reservationIds) {
            ids.add(parse(value));
        }
        return new Lookup(reader.find(ids));
    }

    private static UUID parse(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) {
                return id;
            }
        } catch (IllegalArgumentException notAUuid) {
            // rơi xuống lỗi chung: không nhắc lại giá trị người gọi gửi
        }
        throw invalid("Mã giữ chỗ không hợp lệ");
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError("reservationIds", message)));
    }
}
