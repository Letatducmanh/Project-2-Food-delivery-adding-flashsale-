package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Dòng outbox và nội dung {@code FlashSaleReserved} (tính năng 014, T015; FR-130;
 * contracts/flashsale-reserved-event.md): tập khóa JSON đúng BẰNG bảng của hợp đồng.
 */
class FlashSaleReservedPayloadTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2030-01-03T05:00:00.250Z");

    private static final List<String> CONTRACT_KEYS = List.of("eventId", "eventType", "occurredAt", "reservationId",
            "customerId", "itemId", "sessionId", "dishId", "dishName", "dishImageUrl", "restaurantId", "restaurantName",
            "merchantId", "originalPrice", "salePrice", "quantity", "expiresAt", "recipientName", "recipientPhone",
            "deliveryStreet", "deliveryWard", "deliveryProvince", "deliveryNote");

    @Autowired
    private ReservationWriter writer;

    private record Written(long sessionId, long itemId, ReservationWriter.Reservation reservation,
            Map<String, Object> row, JsonNode payload) {
    }

    private Written write(String dishImageUrl, String note) {
        long sessionId = fixtures.insertSession("Trưa", NOW.minusSeconds(3600), NOW.plusSeconds(3600), "ACTIVE");
        long itemId = fixtures.insertApprovedItem(sessionId, 901, 10, 3, dishImageUrl);
        ReservationWriter.Reservation reservation = writer.write(501, new PurchaseRequest(itemId, 2, "Nguyễn Văn A",
                "0901234567", "12 Lê Lợi", "Bến Nghé", "TP. Hồ Chí Minh", note), NOW);
        List<Map<String, Object>> rows = fixtures.outboxRows();
        assertThat(rows).hasSize(1);
        return new Written(sessionId, itemId, reservation, rows.get(0),
                JSON.readTree((String) rows.get(0).get("payload")));
    }

    @Test
    void theOutboxRowDescribesTheReservationAsPending() {
        Written written = write("https://example.com/bun.jpg", "Gọi trước");

        assertThat(written.row())
                .containsEntry("aggregate_type", "FlashSaleReservation")
                .containsEntry("aggregate_id", written.reservation().reservationId().toString())
                .containsEntry("event_type", "FlashSaleReserved")
                .containsEntry("topic", "flashsale-events")
                .containsEntry("status", "PENDING")
                .containsEntry("retry_count", 0);
        assertThat(written.payload().get("eventId").asString()).isEqualTo(written.row().get("id").toString());
        assertThat(UUID.fromString(written.payload().get("eventId").asString()))
                .isNotEqualTo(written.reservation().reservationId());
    }

    @Test
    void thePayloadHasExactlyTheKeysAndValuesOfTheContract() {
        Written written = write("https://example.com/bun.jpg", "Gọi trước");
        JsonNode payload = written.payload();

        assertThat(payload.propertyNames()).containsExactlyInAnyOrderElementsOf(CONTRACT_KEYS);
        assertThat(payload.get("eventType").asString()).isEqualTo("FlashSaleReserved");
        assertThat(payload.get("occurredAt").asString()).isEqualTo("2030-01-03T05:00:00.250Z");
        assertThat(payload.get("expiresAt").asString()).isEqualTo("2030-01-03T05:05:00.250Z");
        assertThat(payload.get("reservationId").asString())
                .isEqualTo(written.reservation().reservationId().toString());
        assertThat(payload.get("customerId").longValue()).isEqualTo(501);
        assertThat(payload.get("itemId").longValue()).isEqualTo(written.itemId());
        assertThat(payload.get("sessionId").longValue()).isEqualTo(written.sessionId());
        assertThat(payload.get("dishId").longValue()).isEqualTo(901);
        assertThat(payload.get("dishName").asString()).isEqualTo("Món 901");
        assertThat(payload.get("dishImageUrl").asString()).isEqualTo("https://example.com/bun.jpg");
        assertThat(payload.get("restaurantId").longValue()).isEqualTo(144);
        assertThat(payload.get("restaurantName").asString()).isEqualTo("Quán 144");
        assertThat(payload.get("merchantId").longValue()).isEqualTo(77);
        assertThat(payload.get("originalPrice").longValue()).isEqualTo(50000);
        assertThat(payload.get("salePrice").longValue()).isEqualTo(30000);
        assertThat(payload.get("quantity").intValue()).isEqualTo(2);
        assertThat(payload.get("recipientName").asString()).isEqualTo("Nguyễn Văn A");
        assertThat(payload.get("recipientPhone").asString()).isEqualTo("0901234567");
        assertThat(payload.get("deliveryStreet").asString()).isEqualTo("12 Lê Lợi");
        assertThat(payload.get("deliveryWard").asString()).isEqualTo("Bến Nghé");
        assertThat(payload.get("deliveryProvince").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(payload.get("deliveryNote").asString()).isEqualTo("Gọi trước");
    }

    @Test
    void aMissingImageAndAMissingNoteAreNullButStillPresent() {
        JsonNode payload = write(null, null).payload();

        assertThat(payload.propertyNames()).containsExactlyInAnyOrderElementsOf(CONTRACT_KEYS);
        assertThat(payload.get("dishImageUrl").isNull()).isTrue();
        assertThat(payload.get("deliveryNote").isNull()).isTrue();
    }
}
