package vn.giaodoan.flashsale.outbox;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.config.OutboxProperties;
import vn.giaodoan.flashsale.outbox.OutboxRelayRepository.PendingRow;
import vn.giaodoan.flashsale.outbox.SendFailureClassifier.Kind;

/**
 * Một lượt phát outbox lên Kafka (tính năng 014, research.md D215; sao mẫu order-service). Một lượt là một giao dịch:
 *
 * <ol>
 *   <li>chọn và khóa lô ({@link OutboxRelayRepository#lockBatch}): mỗi mã tổng hợp tối đa một dòng, tối đa {@code batch-size};</li>
 *   <li>gửi từng dòng với khóa là {@code aggregate_id}, để các sự kiện cùng mã vào cùng partition; gặp lỗi tạm
 *       thời ngay lúc gửi (chưa có metadata vì Kafka ngừng) thì không gửi phần còn lại của lô, để lượt không kéo dài;</li>
 *   <li>chờ từng xác nhận: Kafka xác nhận thì {@code SENT} (FR-301); lỗi của chính thông điệp thì tăng
 *       {@code retry_count}, tới ngưỡng thì {@code FAILED} (FR-302); lỗi tạm thời thì không đổi gì (FR-303);</li>
 *   <li>commit. Lỗi ở bước cập nhật làm cả lượt rollback; lượt sau gửi lại (giao ít nhất một lần).</li>
 * </ol>
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    /**
     * Giới hạn chờ một xác nhận. {@code delivery.timeout.ms} (10 giây) đã bảo đảm mọi lần gửi kết thúc trước đó; giới hạn này
     * chỉ để một lượt không treo vô hạn nếu cấu hình bị đổi.
     */
    private static final Duration ACK_WAIT = Duration.ofSeconds(15);

    /** Kết quả một lượt. {@code skipped}: số dòng không gửi vì đã gặp lỗi tạm thời lúc gửi. */
    public record RelayResult(int selected, int sent, int temporaryFailures, int messageFailures, int skipped) {

        static final RelayResult EMPTY = new RelayResult(0, 0, 0, 0, 0);
    }

    private final OutboxRelayRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transaction;
    private final OutboxProperties properties;
    private volatile Consumer<UUID> markSentHook;

    public OutboxRelay(OutboxRelayRepository repository, KafkaTemplate<String, String> kafka,
            PlatformTransactionManager transactionManager, OutboxProperties properties) {
        this.repository = repository;
        this.kafka = kafka;
        this.transaction = new TransactionTemplate(transactionManager);
        this.properties = properties;
    }

    /**
     * Điểm chèn lỗi CHỈ dùng trong test: gọi ngay trước mỗi lần đánh {@code SENT}; ném lỗi ở đây giả lập
     * cập nhật database lỗi sau khi Kafka đã nhận. {@code null} (mặc định) là không làm gì.
     */
    public void setMarkSentHook(Consumer<UUID> hook) {
        this.markSentHook = hook;
    }

    public RelayResult runOnce() {
        RelayResult result = transaction.execute(status -> round());
        if (result != null && result.selected() > 0) {
            log.info("Lượt phát outbox: {} dòng được chọn, {} đã phát, {} lỗi tạm thời, {} lỗi thông điệp, {} chưa gửi",
                    result.selected(), result.sent(), result.temporaryFailures(), result.messageFailures(),
                    result.skipped());
        }
        return result == null ? RelayResult.EMPTY : result;
    }

    private RelayResult round() {
        List<PendingRow> batch = repository.lockBatch(properties.batchSize());
        if (batch.isEmpty()) {
            return RelayResult.EMPTY;
        }
        List<CompletableFuture<SendResult<String, String>>> sends = new ArrayList<>(batch.size());
        for (PendingRow row : batch) {
            CompletableFuture<SendResult<String, String>> send = send(row);
            sends.add(send);
            if (failedTemporarilyAlready(send)) {
                break;
            }
        }

        int sent = 0;
        int temporary = 0;
        int message = 0;
        for (int i = 0; i < sends.size(); i++) {
            PendingRow row = batch.get(i);
            Throwable error = awaitAck(sends.get(i));
            if (error == null) {
                Consumer<UUID> hook = markSentHook;
                if (hook != null) {
                    hook.accept(row.id());
                }
                repository.markSent(row.id());
                sent++;
            } else if (error instanceof TimeoutException || SendFailureClassifier.classify(error) == Kind.TEMPORARY) {
                temporary++;
            } else {
                message++;
                recordMessageError(row, error);
            }
        }
        return new RelayResult(batch.size(), sent, temporary, message, batch.size() - sends.size());
    }

    private CompletableFuture<SendResult<String, String>> send(PendingRow row) {
        try {
            return kafka.send(row.topic(), row.aggregateId(), row.payload());
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static boolean failedTemporarilyAlready(CompletableFuture<?> send) {
        if (!send.isCompletedExceptionally()) {
            return false;
        }
        return SendFailureClassifier.classify(send.exceptionNow()) == Kind.TEMPORARY;
    }

    /** {@code null} khi Kafka xác nhận; ngược lại là lỗi (hết giờ chờ là {@link TimeoutException}). */
    private static Throwable awaitAck(CompletableFuture<SendResult<String, String>> send) {
        try {
            send.get(ACK_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            return null;
        } catch (ExecutionException e) {
            return e.getCause() == null ? e : e.getCause();
        } catch (TimeoutException e) {
            return e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new TimeoutException("bị ngắt khi chờ xác nhận");
        }
    }

    private void recordMessageError(PendingRow row, Throwable error) {
        String lastError = SendFailureClassifier.describe(error);
        boolean failed = repository.recordMessageError(row.id(), lastError, properties.maxRetries());
        if (failed) {
            log.warn("Sự kiện outbox {} ({}) của mã tổng hợp {} chuyển FAILED sau {} lần lỗi: {}. Các sự kiện sau của mã này bị"
                    + " giữ tới khi sửa tay (specs/014-fs-giu-suat/quickstart.md mục 7).", row.id(),
                    row.eventType(), row.aggregateId(), row.retryCount() + 1, lastError);
        } else {
            log.info("Sự kiện outbox {} ({}) của mã tổng hợp {} lỗi thông điệp lần {}: {}", row.id(), row.eventType(),
                    row.aggregateId(), row.retryCount() + 1, lastError);
        }
    }
}
