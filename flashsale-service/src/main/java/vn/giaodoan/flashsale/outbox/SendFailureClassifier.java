package vn.giaodoan.flashsale.outbox;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.apache.kafka.common.errors.RetriableException;

/**
 * Phân loại lỗi khi gửi một dòng outbox lên Kafka (tính năng 014, research.md D215; sao mẫu order-service).
 *
 * <ul>
 *   <li>{@link Kind#TEMPORARY}: trong chuỗi nguyên nhân có {@link RetriableException} của Kafka (mất kết nối, hết thời gian
 *       chờ metadata hay xác nhận). Không tăng {@code retry_count}, dòng giữ {@code PENDING} (FR-303).</li>
 *   <li>{@link Kind#MESSAGE}: mọi lỗi khác, coi là lỗi của chính thông điệp (quá lớn, không mã hóa được, topic sai). Tăng
 *       {@code retry_count}, tới ngưỡng thì {@code FAILED} (FR-302).</li>
 * </ul>
 *
 * Duyệt cả chuỗi nguyên nhân vì lỗi thật thường bị bọc nhiều lớp ({@code ExecutionException},
 * {@code KafkaProducerException} của Spring, {@code KafkaException} của client).
 */
public final class SendFailureClassifier {

    /** Độ dài tối đa của {@code last_error} (FR-302). */
    public static final int MAX_ERROR_LENGTH = 500;

    public enum Kind {
        TEMPORARY,
        MESSAGE
    }

    private SendFailureClassifier() {
    }

    public static Kind classify(Throwable error) {
        for (Throwable cause : chain(error)) {
            if (cause instanceof RetriableException) {
                return Kind.TEMPORARY;
            }
        }
        return Kind.MESSAGE;
    }

    /** Tên lớp và thông điệp của nguyên nhân gốc, cắt còn {@value #MAX_ERROR_LENGTH} ký tự, để ghi {@code last_error}. */
    public static String describe(Throwable error) {
        Throwable root = error;
        for (Throwable cause : chain(error)) {
            root = cause;
        }
        String text = root.getClass().getName() + ": " + root.getMessage();
        return text.length() <= MAX_ERROR_LENGTH ? text : text.substring(0, MAX_ERROR_LENGTH);
    }

    /** Chuỗi nguyên nhân từ ngoài vào trong, dừng khi gặp lại một lỗi đã thấy (chuỗi vòng). */
    private static List<Throwable> chain(Throwable error) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Throwable> list = new ArrayList<>();
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            list.add(cause);
        }
        return list;
    }
}
