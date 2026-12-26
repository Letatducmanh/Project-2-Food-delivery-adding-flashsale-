package vn.giaodoan.order.flashsale;

import java.sql.SQLException;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.cart.CartStoreUnavailableException;
import vn.giaodoan.order.config.FlashSaleEventConsumerConfig;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Bộ nghe {@code flashsale-events} (tính năng 015; research.md D229, D230). Mọi lỗi được LÀM SẠCH trước khi ném, vì bộ xử
 * lý lỗi in cả vết ngăn xếp và topic thông điệp hỏng mang thông báo lỗi trong header: không giữ {@code cause}, không giữ
 * thông báo gốc (lỗi PostgreSQL chứa "Failing row contains (...)" với tên và địa chỉ người nhận). Lỗi sẽ vào topic thông
 * điệp hỏng (thông điệp hỏng, "lỗi khác") được ghi một dòng {@code WARN} đã làm sạch trước khi ném, vì đẩy vào topic thành
 * công thì spring-kafka không ghi dòng nào; phụ thuộc tạm thời không ghi {@code WARN} mỗi lần thử.
 */
@Component
public class FlashSaleEventListener {

    public static final String LISTENER_ID = "order-flashsale-events";

    private static final Logger log = LoggerFactory.getLogger(FlashSaleEventListener.class);

    private static final String BAD_EVENT_ID = "eventId không phải UUID";

    private final FlashSaleOrderService service;
    private final JsonMapper mapper;

    public FlashSaleEventListener(FlashSaleOrderService service, JsonMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @KafkaListener(id = LISTENER_ID, topics = FlashSaleEventConsumerConfig.FLASHSALE_EVENTS,
            groupId = FlashSaleEventConsumerConfig.GROUP_ID,
            containerFactory = FlashSaleEventConsumerConfig.CONTAINER_FACTORY)
    public void onMessage(ConsumerRecord<String, String> record) {
        try {
            service.process(record.topic(), record.value());
        } catch (InvalidEventException ex) {
            log.warn("{}", cleaned(record.value(), ex));
            // Thông báo của phong bì chỉ chứa giá trị ở trường hợp eventId sai dạng
            String detail = ex.getMessage().startsWith(BAD_EVENT_ID) ? BAD_EVENT_ID : ex.getMessage();
            throw new InvalidEventException(detail);
        } catch (RuntimeException ex) {
            throw sanitize(record.value(), ex);
        }
    }

    private RuntimeException sanitize(String value, RuntimeException ex) {
        String message = cleaned(value, ex);
        boolean temporary = ex instanceof CartStoreUnavailableException
                || (ex instanceof ApiException api && api.code() == ErrorCode.RESTAURANT_SERVICE_UNAVAILABLE);
        if (temporary) {
            return new FlashSaleDependencyUnavailableException(message);
        }
        log.warn("{}", message);
        return new FlashSaleEventFailedException(message);
    }

    private String cleaned(String value, RuntimeException ex) {
        return "Xử lý FlashSaleReserved lỗi: reservationId=" + uuidField(value, "reservationId") + ", eventId="
                + uuidField(value, "eventId") + ", lỗi=" + ex.getClass().getSimpleName() + ", sqlState=" + sqlState(ex);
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
