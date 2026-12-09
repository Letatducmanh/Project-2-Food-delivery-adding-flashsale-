package vn.giaodoan.payment.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Đồng hồ hệ thống (UTC) làm bean để mã đọc giờ qua {@link Clock} và test thay bằng đồng hồ đổi được. Mọi thời điểm lưu
 * database là UTC ({@code TIMESTAMPTZ}); múi giờ GMT+7 chỉ dùng khi nói chuyện với VNPay.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
