package vn.giaodoan.order.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Đồng hồ UTC dùng chung cho mọi mốc thời gian của đơn và giỏ (thời gian lưu là {@code TIMESTAMPTZ} UTC). Test thay bằng
 * đồng hồ đổi được (bean {@code @Primary}) để kiểm hạn giỏ, hạn xác nhận và mã đơn theo ngày.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
