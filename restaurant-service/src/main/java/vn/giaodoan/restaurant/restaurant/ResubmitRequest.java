package vn.giaodoan.restaurant.restaurant;

import tools.jackson.databind.JsonNode;

/**
 * Thân {@code POST /restaurants/me/resubmit} (contracts/restaurant-api.md mục 5): chỉ có {@code version} bắt buộc, giữ
 * dạng {@link JsonNode} để {@link MerchantRestaurantService} kiểm chặt kiểu (xem {@link JsonValues}).
 */
public record ResubmitRequest(JsonNode version) {
}
