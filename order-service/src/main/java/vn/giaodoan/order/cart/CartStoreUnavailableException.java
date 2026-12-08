package vn.giaodoan.order.cart;

import org.springframework.http.HttpStatus;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/** Redis lỗi khi thao tác giỏ hoặc đặt hàng: {@code 503 CART_STORE_UNAVAILABLE} (research.md D92). */
public class CartStoreUnavailableException extends ApiException {

    public CartStoreUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.CART_STORE_UNAVAILABLE,
                "Giỏ hàng tạm thời không dùng được, vui lòng thử lại sau");
    }
}
