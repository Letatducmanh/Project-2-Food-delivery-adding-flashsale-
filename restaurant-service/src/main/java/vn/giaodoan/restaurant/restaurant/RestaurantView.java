package vn.giaodoan.restaurant.restaurant;

import java.util.List;

import vn.giaodoan.restaurant.document.DocumentView;

/**
 * Hồ sơ nhà hàng trả cho chủ quán và Admin (contracts/restaurant-api.md mục 0). {@code submittedAt} là {@code created_at};
 * thời gian là chuỗi ISO-8601 UTC; {@code documents} không gồm giấy {@code SUPERSEDED}. Tính năng 007 thêm Ở CUỐI (sau
 * {@code documents}) ba trường: {@code description} (được {@code null}), {@code hasLogo} và {@code hasCover} (cờ; không
 * bao giờ lộ khóa tệp hay đường dẫn). Chưa có giờ mở cửa nên trường đó không xuất hiện.
 */
public record RestaurantView(
        Long id,
        Integer version,
        Long ownerId,
        String name,
        String phone,
        String street,
        String ward,
        String province,
        Long deliveryFee,
        ApprovalStatus approvalStatus,
        String reviewNote,
        Long reviewedBy,
        String reviewedAt,
        OperatingStatus operatingStatus,
        String submittedAt,
        List<CuisineView> cuisines,
        List<DocumentView> documents,
        String description,
        boolean hasLogo,
        boolean hasCover) {

    /**
     * Chỉ ghi mã, phiên bản, chủ quán và hai trạng thái. Không ghi số điện thoại, địa chỉ, lý do từ chối hay các giấy tờ:
     * Spring ghi {@code toString()} của thân phản hồi ở DEBUG ({@code Writing [...]}). JSON trả ra không đổi.
     */
    @Override
    public String toString() {
        return "RestaurantView[id=" + id + ", version=" + version + ", ownerId=" + ownerId + ", approvalStatus="
                + approvalStatus + ", operatingStatus=" + operatingStatus + "]";
    }
}
