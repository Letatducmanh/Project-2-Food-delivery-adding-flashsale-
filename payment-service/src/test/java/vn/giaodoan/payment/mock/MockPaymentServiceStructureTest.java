package vn.giaodoan.payment.mock;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.payment.PaymentRepository;
import vn.giaodoan.payment.payment.PaymentTransactionStore;

/**
 * Hình dạng của {@code MockPaymentService} (tính năng 012, research.md D164; FR-138 của 011, Hiến chương II): đường Mock
 * <b>không có câu cập nhật nào của riêng nó</b> và chỉ đi qua {@link VnpayIpnService}; không dùng {@code RestTemplate},
 * {@code WebClient} hay {@code FeignClient} (gọi trong cùng tiến trình, không vòng ra HTTP). Không cần Docker.
 */
class MockPaymentServiceStructureTest {

    private static final String SERVICE = "vn.giaodoan.payment.mock.MockPaymentService";
    private static final Path SOURCE = Path.of("src", "main", "java", "vn", "giaodoan", "payment", "mock",
            "MockPaymentService.java");

    private static String source() throws IOException {
        return Files.readString(SOURCE, StandardCharsets.UTF_8);
    }

    @Test
    void theServiceWritesNoRowOfItsOwn() throws IOException {
        String source = source();

        assertThat(source).doesNotContain("JdbcTemplate").doesNotContain(".update(");
        assertThat(source.toUpperCase()).doesNotContain("UPDATE ").doesNotContain("INSERT ").doesNotContain("DELETE ");
    }

    @Test
    void theServiceDependsOnExactlyTheFiveAllowedCollaborators() throws Exception {
        Constructor<?>[] constructors = Class.forName(SERVICE).getConstructors();

        assertThat(constructors).hasSize(1);
        Set<Class<?>> parameters = Arrays.stream(constructors[0].getParameterTypes()).collect(Collectors.toSet());
        assertThat(parameters).containsExactlyInAnyOrder(PaymentRepository.class, PaymentTransactionStore.class,
                VnpayIpnService.class, PaymentProperties.class, Clock.class);
        assertThat(constructors[0].getParameterCount()).as("mỗi phụ thuộc đúng một lần").isEqualTo(5);
    }

    @Test
    void theServiceNeverCallsAnotherServiceOverHttp() throws IOException {
        assertThat(source()).doesNotContain("RestTemplate").doesNotContain("WebClient").doesNotContain("FeignClient")
                .doesNotContain("RestClient").doesNotContain("HttpClient");
    }

    @Test
    void theServiceHasNoTransactionOfItsOwnSoTheIpnServiceKeepsItsOwn() throws Exception {
        Class<?> service = Class.forName(SERVICE);

        assertThat(service.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(Arrays.stream(service.getDeclaredMethods()).filter(m -> m.isAnnotationPresent(Transactional.class)))
                .isEmpty();
    }
}
