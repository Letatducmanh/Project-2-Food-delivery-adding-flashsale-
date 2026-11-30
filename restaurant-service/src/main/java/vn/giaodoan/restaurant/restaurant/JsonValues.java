package vn.giaodoan.restaurant.restaurant;

import java.util.OptionalLong;

import tools.jackson.databind.JsonNode;

/**
 * Đọc số từ thân JSON theo cách CHẶT, không dựa vào ép kiểu mặc định của Jackson (Jackson có thể làm tròn {@code 1.5}
 * thành {@code 1}, hoặc đổi chữ thành số): chỉ nhận số nguyên JSON vừa trong 64 bit. Số thực ({@code 1.5}, {@code 1.0}),
 * chuỗi, mảng, đối tượng, {@code null} và số vượt 64 bit đều bị coi là không hợp lệ.
 */
public final class JsonValues {

    private JsonValues() {
    }

    /** Không có trường, hoặc trường là {@code null}. */
    public static boolean isAbsent(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode();
    }

    /** Số nguyên JSON vừa trong {@code long}; còn lại là rỗng. */
    public static OptionalLong integral(JsonNode node) {
        if (isAbsent(node) || !node.isIntegralNumber() || !node.canConvertToLong()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(node.longValue());
    }
}
