package vn.giaodoan.flashsale.orderevent;

import java.sql.SQLException;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.config.OrderEventConsumerConfig;

/**
 * Bộ nghe {@code order-events} (tính năng 015; research.md D232). Mọi lỗi được LÀM SẠCH trước khi ném, vì bộ xử lý lỗi in
 * cả vết ngăn xếp và topic thông điệp hỏng mang thông báo lỗi trong header: không giữ {@code cause}, không giữ thông báo
 * gốc (lỗi PostgreSQL chứa "Failing row contains (...)" với nội dung cả dòng). Trước khi ném, ghi một dòng {@code WARN} đã
 * làm sạch: đẩy vào topic thông điệp hỏng thành công thì spring-kafka không ghi dòng nào.
 */
@Component
public class OrderEventListener {

    public static final String LISTENER_ID = "flashsale-order-events";

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private static final String BAD_EVENT_ID = "eventId không phải UUID";

    private final IdempotentEventProcessor processor;
    private final OrderEventHandler handler;
    private final JsonMapper mapper;

    public OrderEventListener(IdempotentEventProcessor processor, OrderEventHandler handler, JsonMapper mapper) {
        this.processor = processor;
        this.handler = handler;
        this.mapper = mapper;
    }

    @KafkaListener(id = LISTENER_ID, topics = OrderEventConsumerConfig.ORDER_EVENTS,
            groupId = OrderEventConsumerConfig.GROUP_ID)
    public void onMessage(ConsumerRecord<String, String> record) {
        try {
            processor.process(record.topic(), record.value(), handler);
        } catch (InvalidEventException ex) {
            log.warn("{}", cleaned(record.value(), ex));
            // Thông báo của phong bì chỉ chứa giá trị ở trường hợp eventId sai dạng
            String detail = ex.getMessage().startsWith(BAD_EVENT_ID) ? BAD_EVENT_ID : ex.getMessage();
            throw new InvalidEventException(detail);
        } catch (RuntimeException ex) {
            String message = cleaned(record.value(), ex);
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
