package vn.giaodoan.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.FileSystemResource;

/**
 * Các khoảng thời gian của hai service phải ăn khớp nhau (tính năng 015, T062; research.md D226; SC-007). Đọc giá trị mặc
 * định trong {@code application.yml} của cả hai service; biến môi trường không tham gia. Đây là kiểm số cấu hình, không phải
 * số đo.
 */
class TimingBudgetTest {

    /** Phần dư của mỗi mốc trong SC-007, dành cho phát sự kiện, hỏi order-service và xử lý (A8). */
    private static final Duration MARGIN = Duration.ofSeconds(10);

    private final PropertySourcesPropertyResolver flashSale = read(Path.of("src/main/resources/application.yml"));
    private final PropertySourcesPropertyResolver order =
            read(Path.of("../order-service/src/main/resources/application.yml"));

    @Test
    void theGracePeriodOutlastsAnOrderStillBeingWritten() {
        Duration grace = duration(flashSale, "app.flashsale.sweep.grace");
        Duration budget = duration(order, "app.flashsale-order.write.max-duration");
        Duration idle = duration(order, "app.flashsale-order.write.idle-timeout");

        assertThat(grace).isGreaterThanOrEqualTo(budget.plus(idle).plusSeconds(15));
    }

    @Test
    void anUnpaidReservationCanBeSoldAgainWithinTheBoundOfSc007() {
        Duration paymentGrace = duration(order, "app.order.expiry.payment-grace");
        Duration expiryInterval = duration(order, "app.order.expiry.interval");
        Duration publishInterval = duration(order, "app.outbox.publisher.interval");

        assertThat(paymentGrace.plus(expiryInterval).plus(MARGIN)).isEqualTo(Duration.ofSeconds(50));
        assertThat(publishInterval).isLessThan(MARGIN);
    }

    @Test
    void aReservationWithoutAnOrderCanBeSoldAgainWithinTheBoundOfSc007() {
        Duration grace = duration(flashSale, "app.flashsale.sweep.grace");
        Duration interval = duration(flashSale, "app.flashsale.sweep.interval");
        Duration lookup = Duration.ofMillis(millis("connectTimeout") + millis("readTimeout"));

        assertThat(grace.plus(interval).plus(MARGIN)).isEqualTo(Duration.ofSeconds(50));
        assertThat(lookup).isLessThan(MARGIN);
    }

    /** Khoảng đệm đối soát đủ cho suất của đơn không trả tiền được hoàn trước khi đối soát (tính năng 015, D239). */
    @Test
    void theReconciliationBufferLetsUnpaidStockComeBackFirst() {
        Duration buffer = duration(flashSale, "app.flashsale.reconcile.buffer");
        Duration sweepPath = duration(flashSale, "app.flashsale.sweep.grace")
                .plus(duration(flashSale, "app.flashsale.sweep.interval")).plusSeconds(30);
        Duration cancelPath = duration(order, "app.order.expiry.payment-grace")
                .plus(duration(order, "app.order.expiry.interval"))
                .plus(duration(order, "app.outbox.publisher.interval"));

        assertThat(buffer).isGreaterThanOrEqualTo(sweepPath).isGreaterThan(cancelPath);
    }

    private long millis(String name) {
        return Long.parseLong(
                flashSale.getRequiredProperty("spring.cloud.openfeign.client.config.order-service." + name));
    }

    private static Duration duration(PropertySourcesPropertyResolver properties, String key) {
        return DurationStyle.detectAndParse(properties.getRequiredProperty(key));
    }

    private static PropertySourcesPropertyResolver read(Path yaml) {
        assertThat(Files.isRegularFile(yaml)).as("%s", yaml).isTrue();
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new FileSystemResource(yaml));
        Properties properties = factory.getObject();
        MutablePropertySources sources = new MutablePropertySources();
        sources.addLast(new PropertiesPropertySource("yaml", properties));
        return new PropertySourcesPropertyResolver(sources);
    }
}
