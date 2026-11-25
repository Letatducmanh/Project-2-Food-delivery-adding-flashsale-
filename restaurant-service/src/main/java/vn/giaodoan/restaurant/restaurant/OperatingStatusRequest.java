package vn.giaodoan.restaurant.restaurant;

import java.util.Optional;

import tools.jackson.databind.JsonNode;

/**
 * Thân {@code PUT /restaurants/me/operating-status} (contracts/restaurant-api.md mục 8). {@code status} giữ nguyên dạng
 * {@link JsonNode} và được kiểm CHẶT bằng {@link #parsed()}: chỉ nhận chuỗi JSON đúng chữ {@code "OPEN"} hoặc
 * {@code "PAUSED"}. Không bind thẳng vào {@link OperatingStatus}: bind enum cho lỗi 400 không có
 * {@code errors[].field = status}, và số {@code 0}/{@code 1} có thể bị đọc thành thứ tự của enum. Không cần
 * {@code version}; trường lạ (kể cả {@code version} thừa) bị bỏ qua.
 */
public record OperatingStatusRequest(JsonNode status) {

    /** Trạng thái hợp lệ, hoặc rỗng nếu thiếu, {@code null}, không phải chuỗi, hoặc không đúng {@code OPEN}/{@code PAUSED}. */
    public Optional<OperatingStatus> parsed() {
        if (JsonValues.isAbsent(status) || !status.isString()) {
            return Optional.empty();
        }
        return switch (status.stringValue()) {
            case "OPEN" -> Optional.of(OperatingStatus.OPEN);
            case "PAUSED" -> Optional.of(OperatingStatus.PAUSED);
            default -> Optional.empty();
        };
    }

    /** Không in giá trị người gọi gửi (có thể dài hoặc là thân thô). */
    @Override
    public String toString() {
        return "OperatingStatusRequest[status=" + parsed().map(Enum::name).orElse("(không hợp lệ hoặc thiếu)") + "]";
    }
}
