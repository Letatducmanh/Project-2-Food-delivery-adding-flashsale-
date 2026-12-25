package vn.giaodoan.order.flashsale;

import java.sql.SQLException;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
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
 * thông báo gốc (lỗi PostgreSQL chứa "Failing row contains (...)" với tên và địa chỉ người nhận).
 */
@Component
public class FlashSaleEventListener {

    public static final String LISTENER_ID = "order-flashsale-events";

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
            // Thông báo của phong bì chỉ chứa giá trị ở trường hợp eventId sai dạng
            String detail = ex.getMessage().startsWith(BAD_EVENT_ID) ? BAD_EVENT_ID : ex.getMessage();
            throw new InvalidEventException(detail);
        } catch (RuntimeException ex) {
            throw sanitize(record.value(), ex);
        }
    }

    private RuntimeException sanitize(String value, RuntimeException ex) {
        String message = "Xử lý FlashSaleReserved lỗi: reservationId=" + uuidField(value, "reservationId")
                + ", eventId=" + uuidField(value, "eventId") + ", lỗi=" + ex.getClass().getSimpleName()
                + ", sqlState=" + sqlState(ex);
        boolean temporary = ex instanceof CartStoreUnavailableException
                || (ex instanceof ApiException api && api.code() == ErrorCode.RESTAURANT_SERVICE_UNAVAILABLE);
        return temporary ? new FlashSaleDependencyUnavailableException(message)
                : new FlashSaleEventFailedException(message);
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
