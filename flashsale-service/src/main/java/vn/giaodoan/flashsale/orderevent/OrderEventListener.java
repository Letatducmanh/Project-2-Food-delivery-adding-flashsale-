package vn.giaodoan.flashsale.orderevent;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.event.consumer.EventHandler;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.config.OrderEventConsumerConfig;
import vn.giaodoan.flashsale.release.DependencyFailureClassifier;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;

/**
 * Bộ nghe {@code order-events} (tính năng 015; research.md D232). Mọi lỗi được LÀM SẠCH trước khi ném, vì bộ xử lý lỗi in
 * cả vết ngăn xếp và topic thông điệp hỏng mang thông báo lỗi trong header: không giữ {@code cause}, không giữ thông báo
 * gốc (lỗi PostgreSQL chứa "Failing row contains (...)" với nội dung cả dòng). Trước khi ném, ghi một dòng {@code WARN} đã
 * làm sạch: đẩy vào topic thông điệp hỏng thành công thì spring-kafka không ghi dòng nào.
 *
 * <p>Redis hoặc cơ sở dữ liệu không dùng được thì thử lại không giới hạn (D232, D244): chỉ lần thử đầu của một thông điệp
 * ghi {@code WARN} để biết là đang chờ, các lần sau im lặng.
 */
@Component
public class OrderEventListener {

    public static final String LISTENER_ID = "flashsale-order-events";

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private static final String BAD_EVENT_ID = "eventId không phải UUID";

    private final IdempotentEventProcessor processor;
    private final OrderEventHandler handler;
    private final JsonMapper mapper;

    /** Vị trí của thông điệp đang chờ phụ thuộc ở mỗi partition, để chỉ ghi {@code WARN} ở lần thử đầu. */
    private final Map<Integer, Long> waiting = new ConcurrentHashMap<>();

    public OrderEventListener(IdempotentEventProcessor processor, OrderEventHandler handler, JsonMapper mapper) {
        this.processor = processor;
        this.handler = handler;
        this.mapper = mapper;
    }

    @KafkaListener(id = LISTENER_ID, topics = OrderEventConsumerConfig.ORDER_EVENTS,
            groupId = OrderEventConsumerConfig.GROUP_ID)
    public void onMessage(ConsumerRecord<String, String> record) {
        // Kết nối đứt giữa giao dịch thì lỗi của lệnh hoàn tác thay mất lỗi gốc, nên phải giữ lỗi của handler
        AtomicReference<RuntimeException> original = new AtomicReference<>();
        EventHandler keepingOriginal = event -> {
            try {
                handler.handle(event);
            } catch (RuntimeException ex) {
                original.set(ex);
                throw ex;
            }
        };
        try {
            processor.process(record.topic(), record.value(), keepingOriginal);
            waiting.remove(record.partition());
        } catch (InvalidEventException ex) {
            waiting.remove(record.partition());
            log.warn("{}", cleaned(record.value(), ex));
            // Thông báo của phong bì chỉ chứa giá trị ở trường hợp eventId sai dạng
            String detail = ex.getMessage().startsWith(BAD_EVENT_ID) ? BAD_EVENT_ID : ex.getMessage();
            throw new InvalidEventException(detail);
        } catch (RuntimeException thrown) {
            RuntimeException ex = original.get() == null ? thrown : original.get();
            String message = cleaned(record.value(), ex);
            boolean redisDown = ex instanceof DependencyUnavailableException;
            if (redisDown || DependencyFailureClassifier.isDatabaseUnavailable(ex)
                    || DependencyFailureClassifier.isDatabaseUnavailable(thrown)) {
                Long previous = waiting.put(record.partition(), record.offset());
                if (previous == null || previous != record.offset()) {
                    log.warn("Đang chờ {} dùng được, thử lại tới khi được. {}",
                            redisDown ? "Redis" : "cơ sở dữ liệu", message);
                }
                throw new DependencyUnavailableException(message);
            }
            waiting.remove(record.partition());
            log.warn("{}", message);
            throw new OrderEventFailedException(message);
        }
    }

    private String cleaned(String value, RuntimeException ex) {
        return "Xử lý sự kiện order-events lỗi: reservationId=" + uuidField(value, "reservationId")
                + ", eventId=" + uuidField(value, "eventId") + ", lỗi=" + ex.getClass().getSimpleName()
                + ", sqlState=" + sqlState(ex);
    }

    /** Chỉ in giá trị đúng dạng UUID chuẩn: chuỗi khác có thể là dữ liệu cá nhân đặt nhầm trường. */
    private String uuidField(String value, String field) {
        try {
            JsonNode node = mapper.readTree(value).get(field);
            UUID id = UUID.fromString(node.asString());
            return id.toString().equalsIgnoreCase(node.asString()) ? id.toString() : "?";
        } catch (RuntimeException unreadable) {
            return "?";
        }
    }

    private static String sqlState(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return "-";
    }
}
