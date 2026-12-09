package vn.giaodoan.event.consumer;

import java.util.UUID;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phong bì của một sự kiện nhận từ Kafka: {@code eventId} (UUID), {@code eventType}, topic đã nhận, và toàn bộ nội dung JSON
 * để service đọc các trường còn lại theo hợp đồng của topic.
 *
 * @param eventId   mã sự kiện, khóa chống trùng trong {@code processed_events}
 * @param eventType loại sự kiện, không rỗng
 * @param topic     topic đã nhận thông điệp
 * @param payload   toàn bộ nội dung JSON (một đối tượng)
 */
public record EventEnvelope(UUID eventId, String eventType, String topic, JsonNode payload) {

    /**
     * Đọc phong bì từ giá trị thông điệp dạng chuỗi.
     *
     * @throws InvalidEventException khi giá trị rỗng, không phải đối tượng JSON, thiếu {@code eventId} hay
     *                               {@code eventType}, hoặc {@code eventId} không phải UUID
     */
    public static EventEnvelope parse(String topic, String value, JsonMapper mapper) {
        if (value == null || value.isBlank()) {
            throw new InvalidEventException("Thông điệp rỗng");
        }
        JsonNode root;
        try {
            root = mapper.readTree(value);
        } catch (JacksonException e) {
            throw new InvalidEventException("Thông điệp không phải JSON hợp lệ", e);
        }
        if (root == null || !root.isObject()) {
            throw new InvalidEventException("Thông điệp không phải đối tượng JSON");
        }
        UUID eventId = parseEventId(root.get("eventId"));
        JsonNode type = root.get("eventType");
        if (type == null || !type.isString() || type.asString().isBlank()) {
            throw new InvalidEventException("Thiếu eventType");
        }
        return new EventEnvelope(eventId, type.asString(), topic, root);
    }

    private static UUID parseEventId(JsonNode node) {
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new InvalidEventException("Thiếu eventId");
        }
        try {
            UUID id = UUID.fromString(node.asString());
            // UUID.fromString chấp nhận dạng rút gọn như "1-2-3-4-5"; chỉ nhận dạng chuẩn 36 ký tự
            if (!id.toString().equalsIgnoreCase(node.asString())) {
                throw new IllegalArgumentException("không phải dạng chuẩn");
            }
            return id;
        } catch (IllegalArgumentException e) {
            throw new InvalidEventException("eventId không phải UUID: " + node.asString(), e);
        }
    }
}
