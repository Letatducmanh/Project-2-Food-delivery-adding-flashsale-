package vn.giaodoan.flashsale.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Đồng hồ UTC dùng chung cho mọi quyết định theo thời gian (kiểm giờ phiên, mở, đóng, nạp; FR-307). Không dùng {@code
 * now()} của cơ sở dữ liệu. Test thay bằng đồng hồ đổi được (bean {@code @Primary}) để kiểm ngưỡng đúng một mili giây.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
