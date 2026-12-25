package vn.giaodoan.flashsale.reservation;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.flashsale.security.CurrentUser;

/**
 * Đường mua (tính năng 014; contracts/purchase-api.md). Chỉ {@code CUSTOMER} ({@code RoleInterceptor}); khách luôn là
 * {@code X-User-Id}, thân không có trường khách (FR-101). {@code consumes} khai tường minh vì tham số kiểu {@code String}
 * nếu không sẽ nhận cả {@code text/plain}. Thân đọc nguyên văn để {@link PurchaseValidator} gom mọi lỗi vào một phản hồi.
 */
@RestController
public class ReservationController {

    private final ReserveService service;

    public ReservationController(ReserveService service) {
        this.service = service;
    }

    @PostMapping(path = "/reservations", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationWriter.Reservation reserve(CurrentUser customer,
            @RequestBody(required = false) String body) {
        return service.purchase(customer.userId(), body);
    }
}
