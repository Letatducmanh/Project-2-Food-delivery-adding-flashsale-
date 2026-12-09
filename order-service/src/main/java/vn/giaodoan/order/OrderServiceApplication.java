package vn.giaodoan.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Giỏ hàng, đặt hàng COD và vòng đời đơn (tính năng 008). Service không giải mã token: danh tính đến từ header do
 * api-gateway gắn. Đọc thông tin quán và món của restaurant-service qua OpenFeign có Circuit Breaker và Bulkhead
 * (research.md D81); không ghi sang service khác: thay đổi gửi đi qua outbox, bộ phát định kỳ đưa lên Kafka (tính năng
 * 010).
 */
@SpringBootApplication
@EnableFeignClients
@EnableScheduling
@ConfigurationPropertiesScan
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
