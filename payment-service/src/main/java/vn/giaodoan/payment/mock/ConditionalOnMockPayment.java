package vn.giaodoan.payment.mock;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Điều kiện "đang chạy cổng thanh toán giả lập" (tính năng 012, research.md D162): {@code app.payment.provider=mock} hoặc
 * không đặt (mặc định). <b>Đây là chỗ duy nhất</b> viết điều kiện này cho đường Mock; cùng điều kiện với
 * {@code MockPaymentGateway}. Ở chế độ {@code vnpay}, mọi bean gắn chú thích này không được tạo nên đường
 * {@code POST /payments/orders/{orderId}/mock-result} không tồn tại (SC-011).
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = "mock", matchIfMissing = true)
public @interface ConditionalOnMockPayment {
}
