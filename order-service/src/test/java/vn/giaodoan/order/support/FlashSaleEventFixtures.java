package vn.giaodoan.order.support;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

/**
 * Sự kiện {@code FlashSaleReserved} đủ 23 trường theo mục 2 của {@code specs/014-fs-giu-suat/contracts/flashsale-reserved-event.md}
 * (tính năng 015, T002). Tên, số điện thoại và địa chỉ người nhận là chuỗi đánh dấu ({@link #MARKS}) để test nhật ký tìm
 * được. Mặc định: quán 144, món 901, giá gốc 50.000, giá sale 30.000, 2 suất, hạn 2026-12-25T10:05:00Z.
 */
public final class FlashSaleEventFixtures {

    public static final String TOPIC = "flashsale-events";

    public static final String NAME_MARK = "DAU-TEN-7f3a";
    public static final String PHONE_MARK = "0900000777";
    public static final String STREET_MARK = "DAU-DUONG-7f3a";
    public static final String WARD_MARK = "DAU-PHUONG-7f3a";
    public static final String PROVINCE_MARK = "DAU-TINH-7f3a";
    public static final String NOTE_MARK = "DAU-GHI-CHU-7f3a";

    /** Mọi dấu hiệu dữ liệu cá nhân: không được có trong nhật ký. */
    public static final String[] MARKS =
            {NAME_MARK, PHONE_MARK, STREET_MARK, WARD_MARK, PROVINCE_MARK, NOTE_MARK};

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<String, Object> payload = new LinkedHashMap<>();

    private FlashSaleEventFixtures() {
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("eventType", "FlashSaleReserved");
        payload.put("occurredAt", "2026-12-25T10:00:00Z");
        payload.put("reservationId", UUID.randomUUID().toString());
        payload.put("customerId", 501);
        payload.put("itemId", 31);
        payload.put("sessionId", 7);
        payload.put("dishId", 901);
        payload.put("dishName", "Cơm tấm sườn bì chả");
        payload.put("dishImageUrl", "https://example.com/com-tam.jpg");
        payload.put("restaurantId", 144);
        payload.put("restaurantName", "Quán Cơm Tấm Ba Ghiền");
        payload.put("merchantId", 77);
        payload.put("originalPrice", 50_000);
        payload.put("salePrice", 30_000);
        payload.put("quantity", 2);
        payload.put("expiresAt", "2026-12-25T10:05:00Z");
        payload.put("recipientName", NAME_MARK);
        payload.put("recipientPhone", PHONE_MARK);
        payload.put("deliveryStreet", STREET_MARK);
        payload.put("deliveryWard", WARD_MARK);
        payload.put("deliveryProvince", PROVINCE_MARK);
        payload.put("deliveryNote", NOTE_MARK);
    }

    public static FlashSaleEventFixtures reserved() {
        return new FlashSaleEventFixtures();
    }

    /** Đặt một trường, kể cả giá trị {@code null} hoặc sai kiểu. */
    public FlashSaleEventFixtures with(String field, Object value) {
        payload.put(field, value);
        return this;
    }

    public FlashSaleEventFixtures without(String field) {
        payload.remove(field);
        return this;
    }

    public FlashSaleEventFixtures expiresAt(Instant instant) {
        return with("expiresAt", instant.toString());
    }

    public UUID eventId() {
        return UUID.fromString((String) payload.get("eventId"));
    }

    public UUID reservationId() {
        return UUID.fromString((String) payload.get("reservationId"));
    }

    /** Bản sao cùng mã giữ chỗ và nội dung nhưng {@code eventId} mới. */
    public FlashSaleEventFixtures withNewEventId() {
        FlashSaleEventFixtures copy = new FlashSaleEventFixtures();
        copy.payload.clear();
        copy.payload.putAll(payload);
        copy.payload.put("eventId", UUID.randomUUID().toString());
        return copy;
    }

    public int fieldCount() {
        return payload.size();
    }

    public String json() {
        return JSON.writeValueAsString(payload);
    }
}
