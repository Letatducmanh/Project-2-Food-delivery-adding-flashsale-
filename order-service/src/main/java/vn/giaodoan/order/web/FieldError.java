package vn.giaodoan.order.web;

/** Một lỗi theo trường trong {@code errors[]}. */
public record FieldError(String field, String message) {
}
