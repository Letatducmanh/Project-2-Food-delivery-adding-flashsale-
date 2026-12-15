package vn.giaodoan.payment.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import vn.giaodoan.payment.gateway.VnpaySigner;

/**
 * Dựng dữ liệu {@code payments}, {@code payment_transactions} bằng JDBC và tham số IPN đã ký cho test luồng VNPay (tính
 * năng 011). Khóa ký và mã đối tác luôn do test truyền vào (sinh ngẫu nhiên lúc chạy, research.md D146).
 */
public final class VnpayFixtures {

    public static final long AMOUNT = 105_000;
    public static final Instant PAID_AT = Instant.parse("2026-12-09T08:03:11Z");
    /** {@link #PAID_AT} theo định dạng {@code vnp_PayDate} (GMT+7). */
    public static final String PAID_AT_VNP = "20261209150311";

    private final JdbcTemplate jdbc;

    public VnpayFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Bản ghi VNPAY của khách mặc định, hạn thanh toán {@code deadline}. Trả mã {@code payments.id}. */
    public long payment(long orderId, String status, Instant deadline) {
        return payment(orderId, OrderEvents.CUSTOMER_ID, "VNPAY", status, deadline);
    }

    public long payment(long orderId, long customerId, String method, String status, Instant deadline) {
        boolean paid = "PAID".equals(status) || "REFUNDED".equals(status);
        Instant refundedAt = "REFUNDED".equals(status) ? PAID_AT.plusSeconds(3600) : null;
        return jdbc.queryForObject("""
                INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at, refunded_at,
                    payment_deadline)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, orderId, OrderEvents.orderCode(orderId),
                customerId, method, AMOUNT, status, paid ? Timestamp.from(PAID_AT) : null,
                refundedAt == null ? null : Timestamp.from(refundedAt), deadline == null ? null : Timestamp.from(deadline));
    }

    /** Giao dịch {@code status} của {@code paymentId} với số tiền mặc định; trả {@code txn_ref} ngẫu nhiên. */
    public String transaction(long paymentId, String status) {
        return transaction(paymentId, status, AMOUNT);
    }

    public String transaction(long paymentId, String status, long amount) {
        String txnRef = "DH2612090001T" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        boolean success = "SUCCESS".equals(status);
        jdbc.update("""
                INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, vnp_transaction_no,
                    expires_at, created_at, completed_at)
                VALUES (?, ?, ?, ?, '127.0.0.1', ?, ?, ?, ?)""", paymentId, txnRef, amount, status,
                success ? "14000001" : null, Timestamp.from(PAID_AT.plusSeconds(600)),
                Timestamp.from(PAID_AT.minusSeconds(60)), success ? Timestamp.from(PAID_AT) : null);
        return txnRef;
    }

    /** Giao dịch {@code status} tạo lúc {@code createdAt}, hết hạn 10 phút sau; {@code completed_at} nếu không còn PENDING. */
    public String transaction(long paymentId, String status, Instant createdAt) {
        String txnRef = "DH2612090001T" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        boolean done = !"PENDING".equals(status);
        jdbc.update("""
                INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, vnp_transaction_no,
                    expires_at, created_at, completed_at)
                VALUES (?, ?, ?, ?, '127.0.0.1', ?, ?, ?, ?)""", paymentId, txnRef, AMOUNT, status,
                "SUCCESS".equals(status) ? "14000001" : null, Timestamp.from(createdAt.plusSeconds(600)),
                Timestamp.from(createdAt), done ? Timestamp.from(createdAt.plusSeconds(30)) : null);
        return txnRef;
    }

    /** Lệnh hoàn của {@code paymentId} (chỉ để test đọc). */
    public void refund(long paymentId, String status, String reason, Instant requestedAt) {
        jdbc.update("""
                INSERT INTO refunds (payment_id, amount, reason, status, vnp_request_id, requested_at)
                VALUES (?, ?, ?, ?, ?, ?)""", paymentId, AMOUNT, reason, status,
                UUID.randomUUID().toString().replace("-", ""), Timestamp.from(requestedAt));
    }

    /** Giao dịch {@code PENDING} với {@code txn_ref} cho trước (thử trùng mã). */
    public void transactionWithRef(long paymentId, String txnRef) {
        jdbc.update("""
                INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, expires_at, created_at)
                VALUES (?, ?, ?, 'PENDING', '127.0.0.1', ?, ?)""", paymentId, txnRef, AMOUNT,
                Timestamp.from(PAID_AT.plusSeconds(600)), Timestamp.from(PAID_AT.minusSeconds(60)));
    }

    /** IPN đã ký đúng: số tiền gửi là {@code amountDong × 100}. */
    public static Map<String, String> ipn(String secret, String tmnCode, String txnRef, long amountDong,
            String responseCode, String transactionStatus) {
        return ipnRaw(secret, tmnCode, txnRef, Long.toString(amountDong * 100), responseCode, transactionStatus);
    }

    /** IPN đã ký đúng với {@code vnp_Amount} đưa nguyên văn (để thử số tiền sai kiểu). */
    public static Map<String, String> ipnRaw(String secret, String tmnCode, String txnRef, String vnpAmount,
            String responseCode, String transactionStatus) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_Amount", vnpAmount);
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_BankTranNo", "VNP14012345");
        params.put("vnp_CardType", "ATM");
        params.put("vnp_OrderInfo", "Thanh toan don hang DH2612090001");
        params.put("vnp_PayDate", PAID_AT_VNP);
        params.put("vnp_ResponseCode", responseCode);
        params.put("vnp_TmnCode", tmnCode);
        params.put("vnp_TransactionNo", "14012345");
        params.put("vnp_TransactionStatus", transactionStatus);
        params.put("vnp_TxnRef", txnRef);
        return signed(secret, params);
    }

    /** Ký lại {@code params} (bỏ chữ ký cũ) rồi gắn {@code vnp_SecureHash}. */
    public static Map<String, String> signed(String secret, Map<String, String> params) {
        Map<String, String> copy = new LinkedHashMap<>(params);
        copy.remove(VnpaySigner.SECURE_HASH);
        copy.put(VnpaySigner.SECURE_HASH, VnpaySigner.sign(copy, secret));
        return copy;
    }

    public String paymentStatus(long paymentId) {
        return jdbc.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId);
    }

    public int paymentVersion(long paymentId) {
        return jdbc.queryForObject("SELECT version FROM payments WHERE id = ?", Integer.class, paymentId);
    }

    public String transactionStatus(String txnRef) {
        return jdbc.queryForObject("SELECT status FROM payment_transactions WHERE txn_ref = ?", String.class, txnRef);
    }

    public int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
