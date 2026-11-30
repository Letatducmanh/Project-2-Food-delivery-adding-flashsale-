package vn.giaodoan.restaurant.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hình dạng payload của {@code DishApproved} và {@code DishRejected} (tính năng 005, contracts/restaurant-events.md mục 2,
 * 3; FR-033, FR-034). Test đơn vị: chỉ tên trường, kiểu và những thứ KHÔNG được có. Giá trị lấy từ cơ sở dữ liệu và việc
 * ghi cùng giao dịch được kiểm ở {@code admin/DishEventTest}.
 */
class DishEventPayloadTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID EVENT = UUID.fromString("0b7d9a2e-41c5-4f6a-8e0f-3a9c6d1b7f42");
    private static final Instant AT = Instant.parse("2026-11-25T03:15:42.941803Z");

    private static JsonNode json(Object payload) {
        return JSON.readTree(JSON.writeValueAsString(payload));
    }

    private static Set<String> names(JsonNode node) {
        return new LinkedHashSet<>(node.propertyNames());
    }

    @Test
    void theApprovedPayloadHasExactlyTheDocumentedFields() {
        JsonNode payload = json(new DishApprovedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", AT));

        assertThat(names(payload)).containsExactlyInAnyOrder("eventId", "dishId", "restaurantId", "ownerId",
                "dishName", "occurredAt");
        assertThat(payload.get("eventId").asString()).isEqualTo(EVENT.toString());
        assertThat(payload.get("dishId").isIntegralNumber()).isTrue();
        assertThat(payload.get("dishId").asLong()).isEqualTo(31);
        assertThat(payload.get("restaurantId").asLong()).isEqualTo(7);
        assertThat(payload.get("ownerId").asLong()).isEqualTo(42);
        assertThat(payload.get("dishName").asString()).isEqualTo("Bún bò Huế");
    }

    @Test
    void theRejectedPayloadAddsOnlyTheReason() {
        JsonNode payload = json(new DishRejectedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", "Ảnh món không rõ", AT));

        assertThat(names(payload)).containsExactlyInAnyOrder("eventId", "dishId", "restaurantId", "ownerId",
                "dishName", "reason", "occurredAt");
        assertThat(payload.get("reason").asString()).isEqualTo("Ảnh món không rõ");
    }

    @Test
    void occurredAtIsAnIso8601UtcStringNotANumber() {
        for (JsonNode payload : new JsonNode[] {
                json(new DishApprovedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", AT)),
                json(new DishRejectedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", "Không đạt", AT)) }) {
            assertThat(payload.get("occurredAt").isString()).isTrue();
            assertThat(payload.get("occurredAt").asString()).isEqualTo("2026-11-25T03:15:42.941803Z").endsWith("Z");
            assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(AT);
        }
    }

    @Test
    void neitherPayloadCarriesPriceDescriptionImageOrPhone() {
        for (JsonNode payload : new JsonNode[] {
                json(new DishApprovedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", AT)),
                json(new DishRejectedPayload(EVENT, 31L, 7L, 42L, "Bún bò Huế", "Không đạt", AT)) }) {
            assertThat(names(payload)).doesNotContain("price", "description", "imageKey", "imageUrl", "image", "path",
                    "phone", "street", "restaurantName");
        }
    }
}
