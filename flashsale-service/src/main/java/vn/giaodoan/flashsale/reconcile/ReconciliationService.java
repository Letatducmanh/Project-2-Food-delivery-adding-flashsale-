package vn.giaodoan.flashsale.reconcile;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.config.ReconciliationProperties;
import vn.giaodoan.flashsale.config.ReservationSweepProperties;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.release.DependencyFailureClassifier;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;

/**
 * Đối soát khi đóng phiên (tính năng 015, UC39.2; research.md D239; FR-301 đến FR-308). Mỗi phiên một giao dịch: khóa dòng
 * phiên, khóa dòng các món, so số suất còn trên Redis với số suất chưa hoàn kho, ghi một dòng cho mỗi món. Có món lệch
 * hoặc không đọc được thì đánh dấu phiên ngay và giữ khóa Redis để kiểm tra; phiên khớp thì dọn khóa sau khi commit rồi
 * mới đánh dấu, nên dọn lỗi thì nhịp sau dọn tiếp. Không sửa số liệu nào khác.
 *
 * <p>Redis hoặc cơ sở dữ liệu không dùng được thì dừng cả lượt chạy; lỗi của riêng một phiên thì sang phiên sau.
 */
@Component
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    /** {@code CLEAN_UP}: kết quả đã lưu, còn phải dọn khóa Redis rồi mới đánh dấu phiên. */
    private enum Outcome { DONE, CLEAN_UP }

    private final ReconciliationRepository repository;
    private final StringRedisTemplate redis;
    private final ReconciliationProperties properties;
    private final FlashSaleProperties flashSale;
    private final TransactionTemplate transaction;

    ReconciliationService(ReconciliationRepository repository, StringRedisTemplate redis,
            ReconciliationProperties properties, FlashSaleProperties flashSale, ReservationSweepProperties sweep,
            PlatformTransactionManager transactionManager) {
        ReconciliationProperties.requireBufferCoversSweep(properties.buffer(), sweep);
        this.repository = repository;
        this.redis = redis;
        this.properties = properties;
        this.flashSale = flashSale;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Một lượt chạy: đi hết các phiên đủ tuổi tại {@code now}, hoặc dừng khi phụ thuộc không dùng được. */
    public void runOnce(Instant now) {
        OffsetDateTime endedBy = now.minus(flashSale.purchase().hold()).minus(properties.buffer())
                .atOffset(ZoneOffset.UTC);
        ReconciliationRepository.SessionRef after = ReconciliationRepository.BEFORE_FIRST;
        while (true) {
            List<ReconciliationRepository.SessionRef> page = repository.page(endedBy, after, properties.batchSize());
            for (ReconciliationRepository.SessionRef session : page) {
                if (!reconcile(session.id(), endedBy, now)) {
                    return;
                }
            }
            if (page.size() < properties.batchSize()) {
                return;
            }
            after = page.getLast();
        }
    }

    /** @return {@code false} nếu phải dừng cả lượt chạy */
    private boolean reconcile(long sessionId, OffsetDateTime endedBy, Instant now) {
        // Kết nối đứt giữa giao dịch thì lỗi của rollback thay mất lỗi gốc, nên phải giữ lỗi gốc để phân loại
        AtomicReference<RuntimeException> original = new AtomicReference<>();
        try {
            Outcome outcome = transaction.execute(status -> {
                try {
                    return record(sessionId, endedBy, now);
                } catch (RuntimeException ex) {
                    original.set(ex);
                    throw ex;
                }
            });
            if (outcome == Outcome.CLEAN_UP) {
                deleteKeys(sessionId);
                repository.markReconciled(sessionId, now);
            }
            return true;
        } catch (RuntimeException thrown) {
            RuntimeException failure = original.get() == null ? thrown : original.get();
            if (failure instanceof DependencyUnavailableException) {
                log.warn("Dừng lượt đối soát: {}", failure.getMessage());
                return false;
            }
            if (DependencyFailureClassifier.isDatabaseUnavailable(failure)
                    || DependencyFailureClassifier.isDatabaseUnavailable(thrown)) {
                log.warn("Dừng lượt đối soát: cơ sở dữ liệu không dùng được, sessionId={} ({})", sessionId,
                        failure.getClass().getSimpleName());
                return false;
            }
            log.warn("Lỗi khi đối soát phiên, nhịp sau thử lại: sessionId={} ({}, SQLState={})", sessionId,
                    failure.getClass().getSimpleName(), sqlState(failure));
            return true;
        }
    }

    private Outcome record(long sessionId, OffsetDateTime endedBy, Instant now) {
        if (!repository.lock(sessionId, endedBy)) {
            return Outcome.DONE;
        }
        // Đã có dòng mà chưa đánh dấu: lần trước dọn khóa chưa xong, dọn tiếp chứ không đọc lại số liệu
        if (repository.hasLines(sessionId)) {
            return Outcome.CLEAN_UP;
        }
        if (repository.hasPending(sessionId, now)) {
            return Outcome.DONE;
        }
        List<ReconciliationRepository.Item> items = repository.lockItems(sessionId);
        Map<Long, ReconciliationRepository.Held> held = repository.held(sessionId);
        List<String> stocks = items.isEmpty() ? List.of() : fromRedis(sessionId, () -> redis.opsForValue()
                .multiGet(items.stream().map(item -> FlashSaleKeys.stock(item.id())).toList()));
        boolean mismatched = false;
        boolean unreadable = false;
        for (int index = 0; index < items.size(); index++) {
            ReconciliationRepository.Item item = items.get(index);
            int activeCount = held.get(item.id()).activeCount();
            String raw = stocks.get(index);
            Integer parsed = wholeNumber(raw);
            if (parsed == null) {
                if (raw == null && !held.get(item.id()).everReserved() && !fromRedis(sessionId,
                        () -> redis.hasKey(FlashSaleKeys.item(item.id())))) {
                    log.info("Món chưa từng nạp: sessionId={}, itemId={}", sessionId, item.id());
                } else {
                    unreadable = true;
                    log.warn("Không đối soát được, không đọc được số suất còn lại trên Redis: sessionId={}, itemId={}",
                            sessionId, item.id());
                }
                continue;
            }
            int stockValue = parsed;
            int redisRemaining = stockValue;
            int difference = item.total() - redisRemaining - activeCount;
            repository.insertLine(item.id(), item.total(), redisRemaining, activeCount, now);
            if (difference != 0) {
                mismatched = true;
                log.warn("Đối soát lệch: sessionId={}, itemId={}, total={}, redisRemaining={}, dbActive={}, "
                        + "difference={}", sessionId, item.id(), item.total(), redisRemaining, activeCount, difference);
            }
        }
        if (mismatched || unreadable) {
            repository.markReconciled(sessionId, now);
            return Outcome.DONE;
        }
        return Outcome.CLEAN_UP;
    }

    /** Xóa mọi khóa của phiên bằng lời gọi có ném lỗi, để biết chắc đã xóa trước khi đánh dấu. */
    private void deleteKeys(long sessionId) {
        List<String> keys = new ArrayList<>();
        keys.add(FlashSaleKeys.session(sessionId));
        for (long itemId : repository.itemIds(sessionId)) {
            keys.add(FlashSaleKeys.item(itemId));
            keys.add(FlashSaleKeys.stock(itemId));
            keys.add(FlashSaleKeys.buyers(itemId));
        }
        fromRedis(sessionId, () -> redis.delete(keys));
    }

    private static <T> T fromRedis(long sessionId, Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException ex) {
            if (DependencyFailureClassifier.isRedisUnavailable(ex)) {
                throw new DependencyUnavailableException("Redis không dùng được khi đối soát: sessionId=" + sessionId
                        + ", " + ex.getClass().getSimpleName());
            }
            throw ex;
        }
    }

    private static Integer wholeNumber(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String sqlState(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            if (cause instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
