package vn.giaodoan.flashsale.item;

/** Thân yêu cầu từ chối đăng ký ({@code POST /admin/items/{itemId}/reject}): {@code reason} 1–500 ký tự. */
public record RejectItemRequest(String reason) {
}
