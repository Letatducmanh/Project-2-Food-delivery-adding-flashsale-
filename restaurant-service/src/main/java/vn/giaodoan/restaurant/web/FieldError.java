package vn.giaodoan.restaurant.web;

/** Một lỗi theo trường trong {@code errors[]}. */
public record FieldError(String field, String message) {
}
