package vn.giaodoan.order.flashsale;

import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import tools.jackson.databind.json.JsonMapper;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.order.order.OrderCodeGenerator;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.restaurant.OrderLookupResult;
import vn.giaodoan.order.restaurant.RestaurantLookup;

/**
 * Tạo đơn Flash Sale từ {@code FlashSaleReserved} (tính năng 015; research.md D225 bước 1–6). Mọi lời gọi mạng nằm NGOÀI
 * giao dịch; {@link FlashSaleOrderWriter} làm phần trong giao dịch. Lượt bị bỏ qua ở ngoài giao dịch không ghi
 * {@code processed_events}: nhận lại vẫn ra cùng kết quả.
 */
@Service
public class FlashSaleOrderService {

    private static final int CODE_RETRIES = 3;

    private static final Logger log = LoggerFactory.getLogger(FlashSaleOrderService.class);

    private final JsonMapper mapper;
    private final OrderRepository orders;
    private final RestaurantLookup restaurants;
    private final OrderCodeGenerator codes;
    private final IdempotentEventProcessor processor;
    private final FlashSaleOrderWriter writer;
    private final Clock clock;

    FlashSaleOrderService(JsonMapper mapper, OrderRepository orders, RestaurantLookup restaurants,
            OrderCodeGenerator codes, IdempotentEventProcessor processor, FlashSaleOrderWriter writer, Clock clock) {
        this.mapper = mapper;
        this.orders = orders;
        this.restaurants = restaurants;
        this.codes = codes;
        this.processor = processor;
        this.writer = writer;
        this.clock = clock;
    }

    /**
     * Xử lý một thông điệp của {@code flashsale-events}. Lỗi ném ra chưa làm sạch: bên nhận làm việc đó.
     */
    public void process(String topic, String value) {
        EventEnvelope envelope = EventEnvelope.parse(topic, value, mapper);
        if (!FlashSaleReservedEvent.EVENT_TYPE.equals(envelope.eventType())) {
            return;
        }
        FlashSaleReservedEvent event = FlashSaleReservedEvent.from(envelope);
        if (event.expiredAt(clock.instant())) {
            log.info("Bỏ qua lượt giữ đã quá hạn: reservationId={}", event.reservationId());
            return;
        }
        if (orders.existsByFlashSaleReservationId(event.reservationId())) {
            return;
        }
        // Phí giao trước, mã đơn sau: restaurant-service ngừng lâu thì các lần thử lại không đốt mã đơn
        long shippingFee = shippingFee(event);
        create(topic, value, event, shippingFee);
    }

    private long shippingFee(FlashSaleReservedEvent event) {
        return restaurants.findLookup(List.of(event.dishId()))
                .restaurant(event.restaurantId())
                .map(OrderLookupResult.Restaurant::deliveryFee)
                .orElseThrow(() -> new IllegalStateException(
                        "order-lookup không trả quán " + event.restaurantId()));
    }

    private void create(String topic, String value, FlashSaleReservedEvent event, long shippingFee) {
        String orderCode = codes.next();
        boolean reservationRetried = false;
        int codeRetries = 0;
        while (true) {
            try {
                String code = orderCode;
                processor.process(topic, value, ignored -> writer.write(event, code, shippingFee));
                return;
            } catch (FlashSaleOrderWriter.DuplicateReservationException ex) {
                if (reservationRetried) {
                    throw ex;
                }
                reservationRetried = true;
            } catch (FlashSaleOrderWriter.DuplicateOrderCodeException ex) {
                if (codeRetries >= CODE_RETRIES) {
                    log.error("Trùng mã đơn {} lần liên tiếp: bộ đếm Redis có thể đã bị đặt lại", codeRetries + 1);
                    throw ex;
                }
                codeRetries++;
                orderCode = codes.next();
            }
        }
    }
}
