package vn.giaodoan.flashsale;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên (tính năng 013), giữ suất (014). Service không giải mã token: danh tính đến
 * từ header do api-gateway gắn. Thay đổi trạng thái chỉ nằm trong database của service này; sự kiện được ghi vào
 * bảng outbox trong cùng giao dịch rồi bộ phát ({@code OutboxPublisher}, 014) đưa lên Kafka. Đọc thông tin quán và
 * món của restaurant-service qua OpenFeign có Circuit Breaker và Bulkhead (research.md D193); không ghi sang service khác.
 */
@SpringBootApplication
@EnableFeignClients
@EnableScheduling
@ConfigurationPropertiesScan
public class FlashSaleServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashSaleServiceApplication.class, args);
    }
}
