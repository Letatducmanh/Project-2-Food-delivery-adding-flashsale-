package vn.giaodoan.flashsale.session;

/** Thân yêu cầu sửa phiên ({@code PUT /admin/sessions/{id}}); {@code version} bắt buộc (số nguyên). */
public record UpdateSessionRequest(String name, String startAt, String endAt, Integer version) {
}
