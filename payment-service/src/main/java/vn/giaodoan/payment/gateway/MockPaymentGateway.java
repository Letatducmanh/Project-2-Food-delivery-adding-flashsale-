package vn.giaodoan.payment.gateway;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.giaodoan.payment.config.PaymentProperties;

/**
 * Cổng thanh toán giả lập (research.md D147), dùng khi {@code app.payment.provider=mock} (mặc định). Liên kết dựng bằng
 * cùng {@link VnpaySigner} và cùng bộ tham số như VNPay, chỉ khác địa chỉ gốc {@code app.payment.mock.pay-url} (tên miền
 * {@code .invalid} không phân giải: 011 không có trang giả lập). Hoàn tiền theo {@code app.payment.mock.refund-mode}
 * ({@code accept} hoặc {@code fail}) và các móc điều khiển cho test; truy vấn trạng thái theo {@code app.payment.mock.query-mode} (success, failed, notfound, unknown mặc định), trừ giao dịch đã đánh dấu {@link #markPaid}.
 */
@Component
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentGateway implements PaymentGateway {

    /** Mã đối tác của Mock: hằng, không phải mã VNPay thật (research.md D146). */
    public static final String MOCK_TMN_CODE = "MOCK0001";

    private static final String FAILURE_CODE = "99";

    private final PaymentProperties properties;
    private final boolean refundAccepted;
    private final String queryMode;

    private final Map<String, MockTransaction> transactions = new ConcurrentHashMap<>();
    private final List<String> requestIds = new CopyOnWriteArrayList<>();
    private final AtomicInteger refundCalls = new AtomicInteger();
    private final AtomicInteger failNext = new AtomicInteger();
    private final AtomicInteger throwNext = new AtomicInteger();

    public MockPaymentGateway(PaymentProperties properties) {
        this.properties = properties;
        String mode = properties.mock().refundMode();
        if ("accept".equals(mode)) {
            this.refundAccepted = true;
        } else if ("fail".equals(mode)) {
            this.refundAccepted = false;
        } else {
            throw new IllegalArgumentException("app.payment.mock.refund-mode phải là accept hoặc fail");
        }
        String query = properties.mock().queryMode();
        if (!List.of("success", "failed", "notfound", "unknown").contains(query)) {
            throw new IllegalArgumentException("app.payment.mock.query-mode phải là success, failed, notfound hoặc unknown");
        }
        this.queryMode = query;
    }

    // ------------------------------------------------------------------ PaymentGateway

    @Override
    public PaymentUrl createPaymentUrl(PaymentUrlRequest request) {
        transactions.put(request.txnRef(), new MockTransaction(request.amount()));
        return new PaymentUrl(PaymentUrlBuilder.build(properties.mock().payUrl(), MOCK_TMN_CODE, properties.vnpay(),
                properties.vnpay().hashSecret(), request));
    }

    @Override
    public RefundOutcome refund(RefundCommand command) {
        int call = refundCalls.incrementAndGet();
        requestIds.add(command.requestId());
        if (takeOne(throwNext)) {
            throw new PaymentGatewayException("Mock: lỗi hạ tầng giả lập ở lần gọi " + call);
        }
        if (takeOne(failNext) || !refundAccepted) {
            return new RefundOutcome(false, FAILURE_CODE, null, "Mock: từ chối " + FAILURE_CODE);
        }
        return new RefundOutcome(true, "00", "MOCKR" + call, null);
    }

    @Override
    public TransactionStatusResult queryTransaction(TransactionLookup lookup) {
        // Móc test markPaid thắng chế độ: giao dịch đã đánh dấu là đã trả luôn báo PAID
        MockTransaction transaction = transactions.get(lookup.txnRef());
        if (transaction != null && transaction.paidAt != null) {
            return new TransactionStatusResult(TransactionStatusResult.Status.PAID, "00", "00",
                    "MOCKT" + lookup.txnRef(), "NCB", transaction.amount, transaction.paidAt);
        }
        // Còn lại theo app.payment.mock.query-mode (PAYMENT_MOCK_QUERY_MODE); mặc định unknown: không xác định
        return switch (queryMode) {
            case "success" -> new TransactionStatusResult(TransactionStatusResult.Status.PAID, "00", "00",
                    "MOCKT" + lookup.txnRef(), "NCB", lookup.amount(),
                    lookup.transactionDate() == null ? Instant.now() : lookup.transactionDate().plusSeconds(60));
            case "failed" -> new TransactionStatusResult(TransactionStatusResult.Status.FAILED, "00", "02", null, null,
                    lookup.amount(), null);
            case "notfound" -> new TransactionStatusResult(TransactionStatusResult.Status.NOT_FOUND, "91", null, null,
                    null, null, null);
            default -> new TransactionStatusResult(TransactionStatusResult.Status.UNKNOWN, "99", null, null, null, null,
                    null);
        };
    }

    // ------------------------------------------------------------------ móc điều khiển cho test

    /** Đánh dấu giao dịch (đã tạo liên kết) là đã trả, để {@link #queryTransaction} báo {@code PAID}. */
    public void markPaid(String txnRef) {
        MockTransaction transaction = transactions.get(txnRef);
        if (transaction == null) {
            throw new IllegalArgumentException("Giao dịch Mock chưa từng được tạo");
        }
        transaction.paidAt = Instant.now();
    }

    /** {@code n} lần gọi hoàn tiền kế tiếp bị từ chối (mã {@code 99}), sau đó theo {@code refund-mode}. */
    public void failNextRefunds(int n) {
        failNext.set(n);
    }

    /** {@code n} lần gọi hoàn tiền kế tiếp ném {@link PaymentGatewayException} (giả lập hết thời gian hoặc mất mạng). */
    public void throwOnNextRefunds(int n) {
        throwNext.set(n);
    }

    /** Số lần {@link #refund} đã bị gọi (kể cả lần thất bại và lần ném lỗi). */
    public int refundCalls() {
        return refundCalls.get();
    }

    /** {@code vnp_RequestId} của từng lần gọi hoàn tiền, theo thứ tự (kể cả lặp). */
    public List<String> receivedRequestIds() {
        return List.copyOf(requestIds);
    }

    /** Xóa đếm, danh sách, móc điều khiển và các giao dịch đã tạo. */
    public void reset() {
        transactions.clear();
        requestIds.clear();
        refundCalls.set(0);
        failNext.set(0);
        throwNext.set(0);
    }

    private static boolean takeOne(AtomicInteger counter) {
        while (true) {
            int current = counter.get();
            if (current <= 0) {
                return false;
            }
            if (counter.compareAndSet(current, current - 1)) {
                return true;
            }
        }
    }

    private static final class MockTransaction {
        private final long amount;
        private volatile Instant paidAt;

        private MockTransaction(long amount) {
            this.amount = amount;
        }
    }
}
