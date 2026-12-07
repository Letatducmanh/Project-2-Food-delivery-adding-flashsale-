package vn.giaodoan.order.web;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Đổi mọi lỗi thành thân lỗi chung của contracts/common.md mục 2 (research.md D91). Không bao giờ đưa thân yêu cầu hay
 * chi tiết nội bộ (tên lớp, chuỗi ngoại lệ, SQL) vào thân lỗi hay log: đơn hàng chứa tên, số điện thoại và địa chỉ người
 * nhận, và thông báo lỗi của PostgreSQL chứa nội dung dòng bị từ chối.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String CORRELATION_ID = "X-Correlation-Id";

    /** Tên biến đường dẫn của mã đơn; sai kiểu thì coi như không có đơn (contracts/merchant-order-api.md mục 3). */
    static final String ORDER_ID_VARIABLE = "orderId";

    private static final String TRACE_ID_ATTRIBUTE = GlobalExceptionHandler.class.getName() + ".traceId";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        return respond(ex.status(), ex.code(), ex.getMessage(), ex.errors(), ex.details(), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        // Không đưa ex.getMessage() ra ngoài: có thể chứa đoạn thân yêu cầu
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu yêu cầu không hợp lệ", List.of(),
                null, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleInvalid(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                // lỗi gắn dữ liệu (sai kiểu) có thông điệp kỹ thuật tiếng Anh chứa giá trị người gọi gửi: dùng thông điệp chung
                .map(error -> error.isBindingFailure()
                        ? new FieldError(error.getField(), "Giá trị không hợp lệ")
                        : new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors, null,
                request);
    }

    /**
     * Sai kiểu tham số. Riêng {@code {orderId}} không phải số (ví dụ {@code abc}, vượt {@code long}) là
     * {@code 404 ORDER_NOT_FOUND}, không phải {@code 400} (contracts/order-api.md mục 3–4, merchant-order-api.md mục 3).
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        if (ORDER_ID_VARIABLE.equals(ex.getName())) {
            return respond(HttpStatus.NOT_FOUND, ErrorCode.ORDER_NOT_FOUND, "Không tìm thấy đơn hàng", List.of(), null,
                    request);
        }
        // Không đưa giá trị người gọi gửi hay thông điệp kỹ thuật ra ngoài
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(ex.getName(), "Giá trị không hợp lệ")), null, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(ConstraintViolationException ex, HttpServletRequest request) {
        List<FieldError> errors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldError(lastNode(violation.getPropertyPath().toString()), violation.getMessage()))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors, null,
                request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex, HttpServletRequest request) {
        // Lỗi 4xx của khung Spring MVC (sai phương thức 405, không có đường 404, ...) giữ nguyên mã HTTP
        // thay vì bị đổi thành 500
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return respond(HttpStatus.valueOf(status.value()), codeFor(status), "Yêu cầu không hợp lệ", List.of(), null,
                    request);
        }
        // KHÔNG truyền ngoại lệ làm đối số throwable và không in thông báo của nó: thông báo của PostgreSQL chứa nội dung
        // dòng bị từ chối ("Failing row contains (...)": tên, số điện thoại, địa chỉ người nhận). Chỉ ghi tên lớp ngoại lệ,
        // tên lớp nguyên nhân gốc và vị trí khung đầu của nó (lớp, phương thức, số dòng) để vẫn chẩn đoán được.
        Throwable root = rootCause(ex);
        log.error("Lỗi không dự kiến ({}, nguyên nhân gốc {} tại {}) khi xử lý {} {}, traceId={}",
                ex.getClass().getSimpleName(), root.getClass().getSimpleName(), firstFrame(root), request.getMethod(),
                request.getRequestURI(), traceId(request));
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Đã xảy ra lỗi, vui lòng thử lại sau", List.of(), null, request);
    }

    /** Nguyên nhân gốc (ngoại lệ cuối chuỗi nguyên nhân), giới hạn độ sâu để chuỗi vòng không treo. */
    private static Throwable rootCause(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < 20 && current.getCause() != null && current.getCause() != current; depth++) {
            current = current.getCause();
        }
        return current;
    }

    /**
     * Vị trí khung đầu của stack trace dạng {@code TênLớpĐơnGiản.phươngThức:sốDòng}, hoặc {@code "không rõ"} nếu stack trace
     * rỗng. Chỉ lấy ba thông tin này, không bao giờ dùng {@code getMessage()} hay {@code toString()} của ngoại lệ.
     */
    private static String firstFrame(Throwable ex) {
        StackTraceElement[] stack = ex.getStackTrace();
        if (stack.length == 0) {
            return "không rõ";
        }
        String className = stack[0].getClassName();
        return className.substring(className.lastIndexOf('.') + 1) + "." + stack[0].getMethodName() + ":"
                + stack[0].getLineNumber();
    }

    /**
     * Mã lỗi cho lỗi 4xx của khung. Hợp đồng 008 không có mã riêng cho 415 hay các 4xx khác: chúng mang
     * {@code VALIDATION_ERROR} và giữ mã HTTP gốc.
     */
    private static ErrorCode codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            default -> ErrorCode.VALIDATION_ERROR;
        };
    }

    private static String lastNode(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? path : path.substring(dot + 1);
    }

    /** {@code X-Correlation-Id} nếu có, không thì một UUID mới (nhớ trong yêu cầu để log và thân lỗi dùng cùng giá trị). */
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
            List<FieldError> errors, Map<String, Object> details, HttpServletRequest request) {
        ApiError body = new ApiError(code.name(), message, Instant.now().toString(), traceId(request), errors, details);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
