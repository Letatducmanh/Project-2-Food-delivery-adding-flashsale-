package vn.giaodoan.flashsale.reservation;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import vn.giaodoan.flashsale.security.CurrentUser;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Khách xem lượt giữ của chính mình (tính năng 015; research.md D241; contracts/reservation-status-api.md). Chỉ
 * {@code CUSTOMER} ({@code RoleInterceptor}, luật {@code /reservations/**}); không qua Bulkhead mua, không gọi Redis. Mã nhận
 * dạng chuỗi để mã sai dạng ra {@code 404} như mã không tồn tại, không rơi vào nhánh sai kiểu.
 */
@RestController
public class ReservationStatusController {

    private final ReservationStatusReader statuses;

    public ReservationStatusController(ReservationStatusReader statuses) {
        this.statuses = statuses;
    }

    @GetMapping("/reservations/{id}")
    public ReservationStatusReader.ReservationStatus status(CurrentUser customer, @PathVariable("id") String id) {
        return statuses.find(id, customer.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Không tìm thấy lượt giữ"));
    }
}
