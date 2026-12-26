package vn.giaodoan.flashsale.reservation;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.flashsale.security.CurrentUser;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Đường mua (tính năng 014; contracts/purchase-api.md). Chỉ {@code CUSTOMER} ({@code RoleInterceptor}); khách luôn là
 * {@code X-User-Id}, thân không có trường khách (FR-101). {@code consumes} khai tường minh vì tham số kiểu {@code String}
 * nếu không sẽ nhận cả {@code text/plain}. Thân đọc nguyên văn để {@link PurchaseValidator} gom mọi lỗi vào một phản hồi.
 */
@RestController
public class ReservationController {

    private final ReserveService service;
    private ReservationStatusReader statuses;

    public ReservationController(ReserveService service) {
        this.service = service;
    }

    /** Tiêm riêng để hàm tạo giữ nguyên: test của đường mua (014) dựng controller chỉ với {@link ReserveService}. */
    @Autowired
    void setStatuses(ReservationStatusReader statuses) {
        this.statuses = statuses;
    }

    /**
     * Tính năng 015 (research.md D241): khách xem lượt giữ của mình; không qua Bulkhead mua. Mã nhận dạng chuỗi để mã sai
     * dạng ra {@code 404} như mã không tồn tại, không rơi vào nhánh sai kiểu.
     */
    @GetMapping("/reservations/{id}")
    public ReservationStatusReader.ReservationStatus status(CurrentUser customer, @PathVariable("id") String id) {
        return statuses.find(id, customer.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Không tìm thấy lượt giữ"));
    }

    @PostMapping(path = "/reservations", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationWriter.Reservation reserve(CurrentUser customer,
            @RequestBody(required = false) String body) {
        return service.purchase(customer.userId(), body);
    }
}
