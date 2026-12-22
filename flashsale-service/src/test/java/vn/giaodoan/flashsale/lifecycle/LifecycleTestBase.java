package vn.giaodoan.flashsale.lifecycle;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.outbox.FlashSaleEventWriter;
import vn.giaodoan.flashsale.redis.SessionKeyInvalidator;

/**
 * Nền chung cho test của {@link LifecycleService} (dải 4b): thêm các phụ thuộc để dựng THÊM một đối tượng
 * {@code LifecycleService} (mô phỏng bản service thứ hai) và các hàm đọc outbox. Ngày dùng là năm 2030 như
 * {@link LoadTestBase}; giờ của service do đối số {@code now} của {@code runOnce} điều khiển, không dùng {@code Thread.sleep}.
 */
public abstract class LifecycleTestBase extends LoadTestBase {

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private FlashSaleEventWriter eventWriter;

    @Autowired
    private SessionKeyInvalidator keyInvalidator;

    @Autowired
    private LifecycleHook lifecycleHook;

    /** Một đối tượng {@code LifecycleService} MỚI dùng chung datasource và Redis (bản service thứ hai). */
    protected LifecycleService newLifecycleService() {
        return new LifecycleService(sessionRepository, jdbc, transactionTemplate, loader, eventWriter, keyInvalidator,
                lifecycleHook, properties);
    }

    protected List<Map<String, Object>> outbox() {
        return fixtures.outboxRows();
    }

    /** Dòng outbox duy nhất, đã chắc chắn chỉ có một. */
    protected Map<String, Object> onlyOutboxRow() {
        List<Map<String, Object>> rows = outbox();
        org.assertj.core.api.Assertions.assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    protected JsonNode payloadOf(Map<String, Object> outboxRow) {
        return JSON.readTree((String) outboxRow.get("payload"));
    }

    protected String statusOf(long id) {
        return fixtures.sessionStatus(id);
    }

    /** Tạo thêm một phiên SCHEDULED với khung giờ cho trước; trả mã. */
    protected long scheduledSession(String name, java.time.Instant start, java.time.Instant end) {
        return fixtures.insertSession(name, start, end, "SCHEDULED");
    }
}
