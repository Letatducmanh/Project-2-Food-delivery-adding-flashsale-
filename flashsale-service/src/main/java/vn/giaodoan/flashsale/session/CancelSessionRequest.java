package vn.giaodoan.flashsale.session;

/** Thân yêu cầu hủy phiên ({@code POST /admin/sessions/{id}/cancel}); cả hai trường bắt buộc. */
public record CancelSessionRequest(String reason, Integer version) {
}
