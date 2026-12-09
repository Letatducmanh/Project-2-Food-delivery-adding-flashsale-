package vn.giaodoan.payment.web;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Đổi mọi lỗi thành thân lỗi chung (contracts/payment-api.md mục 1). Không bao giờ đưa chi tiết nội bộ (tên lớp, chuỗi
 * ngoại lệ, SQL, tham số của người gọi) vào thân lỗi hay log: chỉ tên lớp ngoại lệ, tên lớp nguyên nhân gốc và vị trí khung
 * đầu của nó. Đường IPN không đi qua phong bì này khi xử lý (nó tự trả {@code RspCode}); chỉ lỗi của khung (404, 405) áp dụng.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String CORRELATION_ID = "X-Correlation-Id";

    private static final String TRACE_ID_ATTRIBUTE = GlobalExceptionHandler.class.getName() + ".traceId";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        return respond(ex.status(), ex.code(), ex.getMessage(), ex.details(), request);
    }

    /** Sai kiểu tham số ({@code orderId} không phải số nguyên): {@code 400 VALIDATION_ERROR}, không đưa giá trị ra ngoài. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", null, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex, HttpServletRequest request) {
        // Lỗi 4xx của khung Spring MVC (405, 404, 415, ...) giữ nguyên mã HTTP thay vì bị đổi thành 500
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return respond(HttpStatus.valueOf(status.value()), codeFor(status), "Yêu cầu không hợp lệ", null, request);
        }
        Throwable root = rootCause(ex);
        log.error("Lỗi không dự kiến ({}, nguyên nhân gốc {} tại {}) khi xử lý {} {}, traceId={}",
                ex.getClass().getSimpleName(), root.getClass().getSimpleName(), firstFrame(root), request.getMethod(),
                request.getRequestURI(), traceId(request));
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Đã xảy ra lỗi, vui lòng thử lại sau", null, request);
    }

    private static Throwable rootCause(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < 20 && current.getCause() != null && current.getCause() != current; depth++) {
            current = current.getCause();
        }
        return current;
    }

    private static String firstFrame(Throwable ex) {
        StackTraceElement[] stack = ex.getStackTrace();
        if (stack.length == 0) {
            return "không rõ";
        }
        String className = stack[0].getClassName();
        return className.substring(className.lastIndexOf('.') + 1) + "." + stack[0].getMethodName() + ":"
                + stack[0].getLineNumber();
    }

    /** 404 → {@code NOT_FOUND}, 405 → {@code METHOD_NOT_ALLOWED}; các 4xx khác (kể cả 415) mang {@code VALIDATION_ERROR}. */
    private static ErrorCode codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            default -> ErrorCode.VALIDATION_ERROR;
        };
    }

    private static String traceId(HttpServletRequest request) {
        String correlationId = request.getHeader(CORRELATION_ID);
        if (correlationId != null && !correlationId.isBlank()) {
            return correlationId;
        }
        Object generated = request.getAttribute(TRACE_ID_ATTRIBUTE);
        if (generated instanceof String id) {
            return id;
        }
        String id = UUID.randomUUID().toString();
        request.setAttribute(TRACE_ID_ATTRIBUTE, id);
        return id;
    }

    private static ResponseEntity<ApiError> respond(HttpStatus status, ErrorCode code, String message,
            java.util.Map<String, Object> details, HttpServletRequest request) {
        ApiError body = new ApiError(code.name(), message, Instant.now().toString(), traceId(request), details);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
