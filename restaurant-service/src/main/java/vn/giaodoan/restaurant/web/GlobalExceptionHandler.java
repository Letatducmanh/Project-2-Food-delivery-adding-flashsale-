package vn.giaodoan.restaurant.web;

import java.nio.file.FileSystemException;
import java.time.Instant;
import java.util.List;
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
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/**
 * Đổi mọi lỗi thành thân lỗi chung của contracts/restaurant-api.md mục 17. Không bao giờ đưa thân yêu cầu, nội dung
 * tệp, đường dẫn nội bộ của kho tệp hay chi tiết nội bộ (tên lớp, chuỗi ngoại lệ, SQL) vào thân lỗi hay log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String CORRELATION_ID = "X-Correlation-Id";

    private static final String TRACE_ID_ATTRIBUTE = GlobalExceptionHandler.class.getName() + ".traceId";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        return respond(ex.status(), ex.code(), ex.getMessage(), ex.errors(), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        // Không đưa ex.getMessage() ra ngoài: có thể chứa đoạn thân yêu cầu
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu yêu cầu không hợp lệ", List.of(),
                request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleInvalid(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                // lỗi gắn dữ liệu (sai kiểu) có thông điệp kỹ thuật tiếng Anh chứa giá trị người gọi gửi: dùng thông điệp chung
                .map(error -> error.isBindingFailure()
                        ? new FieldError(error.getField(), "Giá trị không hợp lệ")
                        : new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        // Không đưa giá trị người gọi gửi hay thông điệp kỹ thuật ra ngoài
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(ex.getName(), "Giá trị không hợp lệ")), request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(ConstraintViolationException ex, HttpServletRequest request) {
        List<FieldError> errors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldError(lastNode(violation.getPropertyPath().toString()), violation.getMessage()))
                .toList();
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors, request);
    }

    /**
     * Cả yêu cầu vượt {@code spring.servlet.multipart.max-request-size}: 413 không có {@code errors[]}. Lỗi từng tệp
     * quá 10 MiB do mã kiểm và tự ném {@link ApiException} kèm {@code errors[]}. Lớp này vừa là {@link ErrorResponse}
     * vừa là {@link MultipartException}, nên phải có handler riêng (nếu không sẽ thành VALIDATION_ERROR).
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleTooLarge(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return respond(HttpStatus.CONTENT_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE, "Dữ liệu tải lên quá lớn",
                List.of(), request);
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiError> handleMultipart(MultipartException ex, HttpServletRequest request) {
        // Không đưa ex.getMessage() ra ngoài: có thể chứa đường dẫn tạm hoặc tên tệp
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu tải lên không hợp lệ", List.of(),
                request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleMediaType(HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                "Kiểu nội dung không được hỗ trợ", List.of(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex, HttpServletRequest request) {
        // Lỗi 4xx của khung Spring MVC (sai phương thức 405, không có đường 404, ...) giữ nguyên mã HTTP
        // thay vì bị đổi thành 500
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return respond(HttpStatus.valueOf(status.value()), codeFor(status), "Yêu cầu không hợp lệ", List.of(),
                    request);
        }
        if (hasFileSystemCause(ex)) {
            // Thông điệp và stack trace của lỗi hệ thống tệp chứa đường dẫn tuyệt đối của kho: chỉ log tên lớp ngoại
            // lệ, phương thức, đường dẫn yêu cầu và traceId (cùng giá trị trả về cho người gọi)
            log.error("Lỗi hệ thống tệp ({}) khi xử lý {} {}, traceId={}", fileSystemCause(ex).getClass().getSimpleName(),
                    request.getMethod(), request.getRequestURI(), traceId(request));
        } else {
            // KHÔNG truyền ngoại lệ làm đối số throwable và không in thông báo của nó: thông báo của PostgreSQL chứa nội
            // dung dòng bị từ chối ("Failing row contains (...)": tên tệp gốc, số điện thoại, địa chỉ). Chỉ ghi tên lớp
            // ngoại lệ, tên lớp nguyên nhân gốc và vị trí khung đầu của nó (lớp, phương thức, số dòng) để vẫn chẩn đoán được.
            Throwable root = rootCause(ex);
            log.error("Lỗi không dự kiến ({}, nguyên nhân gốc {} tại {}) khi xử lý {} {}, traceId={}",
                    ex.getClass().getSimpleName(), root.getClass().getSimpleName(), firstFrame(root),
                    request.getMethod(), request.getRequestURI(), traceId(request));
        }
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Đã xảy ra lỗi, vui lòng thử lại sau", List.of(), request);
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

    private static boolean hasFileSystemCause(Throwable ex) {
        return fileSystemCause(ex) != null;
    }

    /** Ngoại lệ {@link FileSystemException} đầu tiên trong chuỗi nguyên nhân (kể cả ngoại lệ bị chặn), hoặc {@code null}. */
    private static Throwable fileSystemCause(Throwable ex) {
        // giới hạn độ sâu để chuỗi nguyên nhân vòng không treo
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (current instanceof FileSystemException) {
                return current;
            }
            for (Throwable suppressed : current.getSuppressed()) {
                if (suppressed instanceof FileSystemException) {
                    return suppressed;
                }
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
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
            List<FieldError> errors, HttpServletRequest request) {
        ApiError body = new ApiError(code.name(), message, Instant.now().toString(), traceId(request), errors);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
