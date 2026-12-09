package vn.giaodoan.payment.payment;

import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

/**
 * Sinh {@code vnp_TxnRef} (research.md D149, FR-125): mã đơn hiển thị (12 ký tự) + {@code T} + 8 ký tự hex chữ hoa lấy từ
 * một {@link UUID} ngẫu nhiên, tổng 21 ký tự chỉ gồm chữ và số (VNPay: chữ-số, 1–100 ký tự; cột {@code VARCHAR(50)}). Không
 * lộ ra ngoài API của khách.
 */
@Component
public class TxnRefGenerator {

    private static final int SUFFIX_LENGTH = 8;

    private final Supplier<UUID> uuids;

    public TxnRefGenerator() {
        this(UUID::randomUUID);
    }

    /** Cho test: nguồn {@link UUID} cố định để thử trùng mã. */
    TxnRefGenerator(Supplier<UUID> uuids) {
        this.uuids = uuids;
    }

    public String generate(String orderCode) {
        String hex = uuids.get().toString().replace("-", "").substring(0, SUFFIX_LENGTH).toUpperCase();
        return orderCode + "T" + hex;
    }
}
