package vn.giaodoan.payment.support;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Lớp nền cho test tích hợp của luồng VNPay (tính năng 011): thêm vào {@link PaymentIntegrationTest} khóa ký và mã đối tác
 * <b>sinh ngẫu nhiên lúc chạy</b> (không có hằng khóa nào trong mã test, research.md D146, SC-010) và đồng hồ đổi được
 * {@link MutableClock} (bean {@code @Primary}); trước mỗi test đồng hồ trở lại giờ thật.
 *
 * <p>{@link PaymentIntegrationTest} không đổi thêm: test 010 vẫn chạy với cấu hình mặc định (không khóa, cổng giả).
 */
@Import(VnpayIntegrationTest.TestClockConfig.class)
public abstract class VnpayIntegrationTest extends PaymentIntegrationTest {

    /** Khóa ký của cả lớp test (một giá trị mỗi lần chạy JVM). */
    protected static final String HASH_SECRET = UUID.randomUUID().toString();

    /** Mã đối tác của cả lớp test (một giá trị mỗi lần chạy JVM). */
    protected static final String TMN_CODE = UUID.randomUUID().toString().substring(0, 8).toUpperCase();

    @DynamicPropertySource
    static void vnpaySecrets(DynamicPropertyRegistry registry) {
        registry.add("app.payment.vnpay.hash-secret", () -> HASH_SECRET);
        registry.add("app.payment.vnpay.tmn-code", () -> TMN_CODE);
    }

    /** Đồng hồ đổi được dùng chung cho service và test. */
    @TestConfiguration(proxyBeanMethods = false)
    static class TestClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    protected void resetClock() {
        clock.reset();
    }
}
