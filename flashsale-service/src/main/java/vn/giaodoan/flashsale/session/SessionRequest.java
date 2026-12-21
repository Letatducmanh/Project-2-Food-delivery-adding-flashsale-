package vn.giaodoan.flashsale.session;

/** Thân yêu cầu tạo phiên ({@code POST /admin/sessions}); giờ là chuỗi ISO-8601 có múi giờ, kiểm ở {@link SessionValidator}. */
public record SessionRequest(String name, String startAt, String endAt) {
}
