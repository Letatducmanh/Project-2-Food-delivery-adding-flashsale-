package vn.giaodoan.payment.ipn;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi {@code vnpay_ipn_logs} (research.md D150, FR-131): mỗi lần gọi đúng một dòng. {@code query_params} chỉ giữ tham số bắt
 * đầu bằng {@code vnp_} (theo thứ tự tên), tối đa {@value #MAX_PARAMS} tham số, mỗi giá trị cắt {@value #MAX_VALUE_LENGTH}
 * ký tự, {@code vnp_TmnCode} che thành {@code ***}; {@code txn_ref} cắt {@value #MAX_TXN_REF_LENGTH} ký tự hoặc {@code NULL}.
 * Chỉ ghi, không có {@code UPDATE} nào.
 */
@Component
public class IpnLogStore {

    static final int MAX_PARAMS = 30;
    static final int MAX_VALUE_LENGTH = 200;
    static final int MAX_TXN_REF_LENGTH = 50;
    static final String MASK = "***";

    private static final String INSERT = """
            INSERT INTO vnpay_ipn_logs (txn_ref, query_params, signature_valid, result, rsp_code, received_at)
            VALUES (?, ?::jsonb, ?, ?, ?, ?)""";

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;

    public IpnLogStore(JdbcTemplate jdbc, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    /** Ghi trong giao dịch hiện tại (hoặc tự commit nếu không có giao dịch). */
    public void insert(Map<String, String> params, boolean signatureValid, String result, String rspCode,
            Instant receivedAt) {
        jdbc.update(INSERT, txnRef(params), jsonMapper.writeValueAsString(loggable(params)), signatureValid, result,
                rspCode, Timestamp.from(receivedAt));
    }

    /** Ghi trong giao dịch riêng: dùng khi giao dịch chính đã rollback (kết quả {@code ERROR}). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertIndependently(Map<String, String> params, boolean signatureValid, String result, String rspCode,
            Instant receivedAt) {
        insert(params, signatureValid, result, rspCode, receivedAt);
    }

    private static String txnRef(Map<String, String> params) {
        String value = params.get("vnp_TxnRef");
        if (value == null) {
            return null;
        }
        return value.length() > MAX_TXN_REF_LENGTH ? value.substring(0, MAX_TXN_REF_LENGTH) : value;
    }

    private static Map<String, String> loggable(Map<String, String> params) {
        Map<String, String> sorted = new TreeMap<>();
        params.forEach((name, value) -> {
            if (name != null && name.startsWith("vnp_")) {
                sorted.put(name, value);
            }
        });
        Map<String, String> kept = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (kept.size() == MAX_PARAMS) {
                break;
            }
            String value = entry.getValue() == null ? "" : entry.getValue();
            if (entry.getKey().equals("vnp_TmnCode")) {
                value = MASK;
            } else if (value.length() > MAX_VALUE_LENGTH) {
                value = value.substring(0, MAX_VALUE_LENGTH);
            }
            kept.put(entry.getKey(), value);
        }
        return kept;
    }
}
