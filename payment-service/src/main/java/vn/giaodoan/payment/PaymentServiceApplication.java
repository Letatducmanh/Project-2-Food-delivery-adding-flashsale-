package vn.giaodoan.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.config.ReconcileProperties;
import vn.giaodoan.payment.config.RefundProperties;

/**
 * Thanh toán (tính năng 010: nền và COD). Nhận sự kiện {@code order-events} từ Kafka qua khung Idempotent Consumer dùng
 * chung ({@code event-consumer-common}) và giữ một bản ghi {@code payments} cho mỗi đơn COD. Không có đường HTTP nghiệp
 * vụ (FR-031, C5): cổng 8090 chỉ có vì máy chủ web nhúng, actuator ở cổng quản trị 8091; không ghi hay phát
 * {@code payment-events} ở 010.
 */
@SpringBootApplication
@EnableConfigurationProperties({PaymentProperties.class, RefundProperties.class, ReconcileProperties.class})
@EnableFeignClients
@EnableScheduling
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
