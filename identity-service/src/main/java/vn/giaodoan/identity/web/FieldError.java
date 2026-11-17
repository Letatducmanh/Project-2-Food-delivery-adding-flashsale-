package vn.giaodoan.identity.web;

/** Một lỗi theo trường trong {@code errors[]}. */
public record FieldError(String field, String message) {
}
