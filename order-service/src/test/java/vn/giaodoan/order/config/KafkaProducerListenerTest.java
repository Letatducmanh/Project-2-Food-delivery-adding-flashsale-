package vn.giaodoan.order.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Gửi Kafka lỗi thì nhật ký KHÔNG in khóa và nội dung thông điệp (tính năng 015, research.md D231; FR-403): bean mặc định
 * của Spring Boot in nội dung, mà từ 015 bản ghi vào topic thông điệp hỏng có tên, điện thoại và địa chỉ người nhận. Kafka
 * trỏ tới cổng không có ai nghe nên mọi lần gửi đều lỗi.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "spring.kafka.bootstrap-servers=localhost:1",
        "spring.kafka.producer.properties.max.block.ms=500"})
class KafkaProducerListenerTest extends OrderIntegrationTest {

    private static final String KEY_MARK = "DAU-KHOA-7f3a";
    private static final String VALUE_MARK = "DAU-NOI-DUNG-7f3a";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Test
    void aFailedSendIsLoggedWithoutTheKeyAndTheContent(CapturedOutput output) {
        assertThatThrownBy(() -> kafka.send("order-events", KEY_MARK, "{\"recipientName\":\"" + VALUE_MARK + "\"}")
                .get(10, TimeUnit.SECONDS)).isInstanceOf(Exception.class);

        assertThat(output.getAll()).as("lỗi gửi vẫn được ghi nhật ký").contains("sending a message");
        assertThat(output.getAll()).doesNotContain(VALUE_MARK).doesNotContain(KEY_MARK);
    }
}
